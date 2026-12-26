# Interview Copilot 安全设计（SECURITY）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


> **文档编号**：SECURITY
> **版本**：v0.1.0
> **日期**：2026-11-30
> **状态**：待评审（与设计基线同步冻结）
> **适用产品版本**：V0.1.0
> **唯一事实来源**：`docs/_design-baseline.md`（下称"基线"）
> **维护人**：技术负责人（Lead）
> **评审角色**：安全评审（占位）、后端负责人、桌面端负责人
> **关联文档**：PRD.md、ARCHITECTURE.md、API.md、AI-INTEGRATION.md、DATABASE.md、ELECTRON.md、DEVELOPMENT.md、TEST-PLAN.md、DEPLOYMENT.md、TASK-PLAN.md
> **文档性质**：安全设计说明。本文档不包含可执行代码、测试脚本与构建脚本；所有实现须按 TASK-PLAN.md 另立任务落地。

**一致性声明**

1. 本文档中关于密钥存储方案、本地令牌、CSP、日志脱敏、产品红线的表述，与基线 **§9 安全基线** 逐字一致（见 §1.4 原文引用）；其余技术参数与基线 §4/§5/§6/§7/§8/§11 保持一致。
2. 本文档与基线冲突时，以基线为准。确需偏离时，必须在基线 §14 登记 ADR 编号，并同步修改受影响文档。
3. 基线未覆盖、但为落地安全控制所必需的实现细节，一律以 `> 设计补充：…` 标注，供实现与评审识别，不作为基线约束。
4. 本文档不记录任何尚未发生的开发、测试、验收结果；所有"期望结果"均为验收判据，不代表已通过。

---

## 1. 安全目标与范围

### 1.1 安全目标

| 编号 | 目标 | 可验证判据（验收口径） | 基线依据 |
|---|---|---|---|
| G-01 | **密钥最小暴露面**：AI API Key 明文只出现在用户输入端、Java 进程内存与 Windows Credential Manager 三处 | 渲染进程、Electron 主进程、SQLite 数据库、日志文件中均检索不到明文 Key；GET 接口仅返回 `hasCredential` 与 `keyHint` | §9.1 |
| G-02 | **本地接口仅本机可用**：后端服务只对 127.0.0.1 暴露，且必须携带每次启动（及 Java 后端崩溃重启）轮换的令牌 | 无令牌/错误令牌返回 401 `SECURITY_UNAUTHORIZED`；非 loopback 不可达；非允许 Origin 的跨域请求被拒绝 | §9.3 |
| G-03 | **渲染进程不可信化**：即使 AI 输出或用户输入构造出 XSS，也无法直接取得 Node 能力或绕过净化 | `nodeIntegration:false`、`sandbox:true`、`webviewTag:false`；AI 输出经 `DOMPurify.sanitize` 后才渲染；`window.icp` 仅暴露 §5 白名单 | §9.4、§9.6 |
| G-04 | **用户内容隐私**：提示词/回答默认不写日志、不进入调用日志表；日志必须脱敏 | `privacy.logPromptContent=false`；`ai_call_log` 无内容字段；日志中无 `sk-…`/`Bearer …`/令牌明文 | §9.7 |
| G-05 | **构建与发布可追溯**：依赖版本锁定、lock 文件提交、安装包可校验 | `package-lock.json` 提交且 CI 使用 `npm ci`；安装包提供 SHA-256 校验和 | §9.9 |
| G-06 | **产品红线不可实现**：任何使 AI 使用痕迹或窗口对监考/录屏隐藏的能力都不得进入代码 | 代码库检索无 `setContentProtection`、`SetWindowDisplayAffinity` 等禁用 API；评审检查点全部通过 | §9.8、§0 |

### 1.2 范围（In Scope）

- Electron 主进程、preload、渲染进程（Vue 3）的安全配置与内容安全。
- 随应用启动的 Java 21 / Spring Boot 本地服务（仅 127.0.0.1）的鉴权、CORS、端口与生命周期安全。
- 凭据管理：Windows Credential Manager 主方案、DPAPI 降级方案、凭据的写入/读取/更新/删除/清理。
- 用户数据落盘：SQLite 数据库、日志、窗口状态文件及其权限与保留策略。
- 构建与供应链：npm / Maven 依赖锁定、二进制下载校验、NSIS 安装包完整性说明。
- 产品红线的安全落地与代码审查检查点。

### 1.3 范围外（Out of Scope）

| 范围外项 | 说明 | 依据 |
|---|---|---|
| 云端业务服务器 | 本产品 V0.1 无云端业务服务，不存在服务端集中存储密钥的形态 | §0、§4 |
| 账号体系与多租户 | V0.1 无账号、无登录、无同步 | §0 |
| macOS / Linux 平台 | V0.1 仅 Windows 11；Windows Credential Manager / DPAPI 为平台专属实现 | §0、§1 |
| 自动更新与代码签名 | V0.1 无自动更新、安装包不签名（ADR-011），仅要求 SHA-256 校验与风险提示 | §9.10、§11 |
| 供应商（AI 服务商）侧安全 | 上游如何存储与使用 Key 不由本产品控制，仅通过 HTTPS 传输 | §8 |
| 用户主机 OS 安全 | 杀毒软件、系统补丁、磁盘加密（BitLocker）、管理员权限滥用属用户/IT 责任 | §2 |
| 物理攻击与内存取证 | 具备管理员权限的本地攻击者可读取进程内存与用户目录，本文只做风险告知与残余风险登记 | §4.3 |

### 1.4 与基线 §9 的逐字对应

> 以下引用为基线 §9 原文，作为本文档的规范性要求；实现不得改写、弱化或扩展其适用范围。

**§9.1 API Key 生命周期（原文）**

> **API Key 生命周期**：明文只存在于 (a) 用户输入端 (b) Java 进程内存 (c) Windows Credential Manager（`CRED_TYPE_GENERIC`, `Persist=LOCAL_MACHINE`，target `InterviewCopilot:ai-provider:<providerCode>`，用户名 `interview-copilot`）。渲染进程/主进程/DB/日志均无明文；GET 接口仅返回 `hasCredential` 与 `keyHint`（末 4 位）。

**§9.2 CredMan 实现（原文）**

> **CredMan 实现**：Java + JNA 直接声明 advapi32 的 `CredReadW/CredWriteW/CredDeleteW/CredFree`（JNA 5.19.1 未内置 `WinCred`）；写入失败时**默认不保存**，仅在用户明确确认后降级 DPAPI（`CryptProtectData`，用户级）写 `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`，并在设置页持续展示"降级存储"状态（ADR-019）。启动时如 CredMan 不可用不阻塞应用，禁用保存并提示。

**§9.3 本地 API 防护（原文）**

> **本地 API 防护**：仅 127.0.0.1；32B 随机令牌每启动轮换；常量时间比较（`MessageDigest.isEqual`）；令牌不落盘、不写日志；CORS 允许 `http://localhost:5173`（dev）与 `Origin: null`（file:// prod），其余拒绝；无 CSRF token（本地无浏览器 cookie 会话，靠自定义头 + Origin 校验）。

**§9.4 Electron 加固（原文）**

> **Electron 加固**：`contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、`webviewTag:false`、`webSecurity:true`；preload 仅暴露 §5 白名单；`setWindowOpenHandler` 一律 deny，外链走 `shell.openExternal`（仅 http/https 且非 file）；拦截 `will-navigate` 到非应用 origin；禁用 `remote` 模块。

**§9.5 CSP（原文）**

> **CSP**（生产通过 `session.defaultSession.webRequest.onHeadersReceived` 注入）：`default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self' http://127.0.0.1:*; object-src 'none'; frame-src 'none'; base-uri 'none'`。开发模式放宽 `connect-src` 以支持 Vite HMR，但不得引入远程脚本。

**§9.6 内容安全（原文）**

> **内容安全**：AI 输出必须先 `DOMPurify.sanitize` 再 `v-html`；禁止渲染远程图片（Markdown 图片默认转链接）；外链二次确认。防止 XSS 通过 AI 输出窃取本地令牌。

**§9.7 敏感数据（原文）**

> **敏感数据**：提示词/回答属用户隐私，默认不写日志（`privacy.logPromptContent=false`）；日志脱敏（`sk-...`、`Bearer ...`、`x-api-key` 值）；`ai_call_log` 不存内容。

**§9.8 产品红线的安全落地（原文）**

> **产品红线的安全落地**：不实现窗口对录屏/共享隐藏、不隐藏进程、不改窗口标题伪装、不注入其他进程；工具栏常显产品名与"AI 辅助"标识；悬浮窗用户可随时用快捷键显示/隐藏。

**§9.9 供应链（原文）**

> **供应链**：提交 lock 文件；`npm ci`；Maven 版本全部显式/托管；不引入来源不明的原生模块；安装包未签名，文档必须提示 SmartScreen 风险与本机安装校验方式。

**§9.10 更新与卸载（原文）**

> **更新与卸载**：V0.1 无自动更新；卸载默认保留用户数据（`deleteAppDataOnUninstall=false`）并在卸载页说明。

---

## 2. 安全假设与信任边界

### 2.1 安全假设

| 编号 | 假设 | 若假设不成立的影响 | 处理方式 |
|---|---|---|---|
| A-01 | **单机单用户**：一次运行只有当前 Windows 登录用户使用应用，主进程通过单实例锁保证只启动一个实例 | 多用户/多实例并发写同一 CredMan target 或同一 SQLite 文件，可能互相覆盖 | 依赖 Windows 用户隔离与单实例锁；残余风险见 T-01 |
| A-02 | **本机可信，但可能被恶意软件感染**：操作系统与用户目录不被攻击者持久控制 | 若攻击者已具备同用户代码执行或管理员权限，可读取内存、环境变量与用户目录，本文多数机密性控制失效 | 明确列为残余风险并在 §4.4 登记；不因此弱化前述控制 |
| A-03 | **可能多用户共享同一台 Windows 设备**：其他标准用户账户无法读取当前用户 `%APPDATA%` 与当前用户 CredMan 条目 | 若多用户配置错误或使用同一账户，隔离失效 | 使用用户级 `%APPDATA%` 与用户级凭据；安装为 per-user（`perMachine=false`） |
| A-04 | **无云端业务服务器**：应用不与自建业务后端通信，只与用户配置的 AI 供应商 HTTPS 端点通信 | 无 | 不设计账号/云端密钥托管；不得引入未登记的网络上报 |
| A-05 | **用户从官方渠道获取安装包**：用户按 DEPLOYMENT.md 校验 SHA-256 后安装 | 下载到篡改包则本机安全控制可被绕过 | 发布页提供 SHA-256；文档提示 SmartScreen 风险与校验步骤 |
| A-06 | **用户理解产品边界**：仅在面试方明确允许 AI 辅助的前提下使用；不寻求规避监考 | 用户误用导致合规风险 | 产品红线（§0）+ UI 常显"AI 辅助"标识 + 首次使用提示（设计补充） |

### 2.2 信任边界

```mermaid
flowchart LR
    subgraph T1["信任区 1：用户与 OS"]
        U["用户输入<br/>（Key 明文仅在此瞬时）"]
        OS["Windows 用户会话<br/>ACL / DPAPI 用户密钥"]
    end
    subgraph T2["信任区 2：Electron 主进程（Node）"]
        M["主进程<br/>令牌生成/端口选择/进程托管<br/>不接触 AI Key 明文"]
        P["preload<br/>contextBridge 白名单"]
    end
    subgraph T3["信任区 3：本地 HTTP（127.0.0.1）"]
        API["Java 后端 /api/v1<br/>X-ICP-Token 校验"]
        CS["CredentialService<br/>（唯一解密点）"]
    end
    subgraph T4["信任区 4：渲染进程（可能被 XSS 影响）"]
        R["Vue 3 渲染进程<br/>持有本地令牌，不持有 AI Key"]
        DB["SQLite 数据库<br/>无 Key 明文、无令牌"]
        LOG["日志文件<br/>脱敏后写入"]
    end
    subgraph T5["不可信区"]
        AI["AI 供应商 HTTPS"]
        WEB["外部网页/链接"]
        MAL["本机恶意进程/多用户"]
    end
    U -->|"HTTPS POST 明文 Key（仅进程内存）"| R
    R -->|"POST /providers（loopback + 令牌）"| API
    API --> CS
    CS -->|"credWrite / CryptProtectData"| OS
    CS -->|"credRead → 内存 → Authorization 头"| AI
    M -->|"spawn + ICP_LOCAL_TOKEN"| API
    M --> P --> R
    API --> DB
    M --> LOG
    OS -.->|"同用户进程可枚举"| MAL
    WEB -.->|"外链/远程资源"| R
    T5 -.->|"XSS 载荷经 AI 输出回传"| T4
```

> 设计补充：图中"信任区 3"内的 `CredentialService` 是唯一允许把凭据解密为明文的代码路径；其余后端模块只能拿到"是否已配置"的布尔值与 `keyHint`。渲染进程持有本地令牌（经 preload 下发）是为了调用本地 API，这是设计上的必要暴露；其风险由 G-03（XSS 防护）与 127.0.0.1 绑定共同约束。

### 2.3 不承诺防御的场景

1. 攻击者已获得当前用户或管理员权限（同用户任意代码执行、调试器附加、管理员 dump 内存）。
2. 用户主动把 Key 用聊天工具、截图、日志文件发送给第三方。
3. 用户旁路安装包完整性校验、使用来历不明的"绿色版/破解版"。
4. 用户机器上的杀毒软件/EDR 主动上报进程内存内容。
5. AI 供应商侧的数据留存与二次使用。
6. 屏幕共享/录屏软件捕获应用窗口内容（本产品**不做也不得做**窗口隐藏，见 §4.3 T-07 与 §12）。

---

## 3. 资产清单与分类

### 3.1 资产清单

| ID | 资产 | 机密性 | 完整性 | 可用性 | 存储位置 | 保护手段 | 泄露/损坏影响 |
|---|---|---|---|---|---|---|---|
| A-01 | **AI API Key**（用户配置的各供应商 Key） | 高 | 高 | 中 | Windows Credential Manager：`CRED_TYPE_GENERIC`、`Persist=LOCAL_MACHINE`、target `InterviewCopilot:ai-provider:<providerCode>`、用户名 `interview-copilot`；DPAPI 降级：`%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin` | CredMan 用户会话访问控制 + DPAPI 用户密钥加密；Java 进程仅在发请求前解密到内存；不落 DB、不落日志 | 攻击者可冒用用户额度产生费用、调用供应商接口；若 Key 关联其他服务则扩大损失；需用户到供应商控制台吊销并轮换 |
| A-02 | **本地访问令牌** `ICP_LOCAL_TOKEN` | 高 | 高 | 高 | 仅主进程内存；经环境变量传入 Java 进程；经 preload `icp:backend:get-endpoint` 下发给渲染进程内存 | 每次启动用 `crypto.randomBytes(32).toString('hex')` 生成；仅 127.0.0.1 可用；常量时间比较；不落盘、不写日志 | 同机恶意进程在应用运行期间可冒用令牌调用本地 API（读取会话/发起问答/改配置）；进程退出后令牌随进程消失 |
| A-03 | **用户提示词与 AI 回答** | 高 | 高 | 中 | `%APPDATA%\InterviewCopilot\data\interview-copilot.db`（表 `chat_message.content`、`reasoning_content`；`chat_session.title/system_prompt`） | 明文存储在用户目录，依赖 Windows 用户 ACL 隔离；不写日志；不经云端业务服务器 | 面试题目/个人回答/会话标题泄露，属隐私泄露；删除后 WAL/SHM 中可能仍有残留 |
| A-04 | **SQLite 数据库文件**（含 A-03、供应商与模型配置、设置、`ai_call_log`） | 高 | 高 | 高 | `%APPDATA%\InterviewCopilot\data\interview-copilot.db`，WAL 模式伴生 `-wal`/`-shm` | 用户目录 ACL；CredMan/DPAPI 保存 Key，DB 内仅 `credential_ref`/`key_hint`；`ai_call_log` 不存内容 | 同上；数据库被篡改可导致配置错误、模型参数被改、`base_url` 被改指向攻击者端点（进而窃取 Key 的出路之一，见 T-01） |
| A-05 | **日志** | 中 | 中 | 中 | `%APPDATA%\InterviewCopilot\logs\main.log`（electron-log）、`logs\server.log`（logback）；dev 为 `%APPDATA%\InterviewCopilot-dev\logs\*` | 写入前脱敏（`sk-*`、`Bearer *`、`x-api-key` 值、令牌、路径用户名）；默认不记录提示词内容；级别受限 | 日志若含未脱敏的 Key/令牌 → 等同 A-01/A-02 泄露；含提示词 → 等同 A-03 泄露；含路径用户名 → 泄露本机账户名 |
| A-06 | **安装包与构建产物** | 中 | 高 | 高 | 发布渠道 `InterviewCopilot-${version}-${arch}-setup.exe`；本机 `dist/`（gitignore） | 未签名（ADR-011）+ 发布 SHA-256 校验和；NSIS per-user 安装；`asar:true` | 被篡改的安装包可植入后门，进而读取 A-01/A-02/A-03；未签名无法靠系统签名链自证来源 |
| A-07 | **会话与配置元数据**（会话标题、provider 配置 `base_url`/`extra_headers`、模型参数、快捷键、窗口状态） | 中 | 高 | 中 | DB 表 `chat_session`、`ai_provider`、`ai_model`、`app_setting`；`%APPDATA%\InterviewCopilot\window-state.json` | 用户目录 ACL；`extra_headers` 仅允许非密头部（鉴权头由适配器注入），禁止写入 Key；DB 任何列无明文 Key（评审检查点） | 元数据泄露可暴露使用习惯与供应商选择；`base_url` 被篡改 = 流量劫持入口 |
| A-08 | **Uninstall/Backup 相关用户数据** | 中 | 中 | 低 | 卸载默认保留 `%APPDATA%\InterviewCopilot` | 卸载页说明保留行为（`deleteAppDataOnUninstall=false`） | 用户误以为已卸载但数据仍在，共享机器上可能被后续用户/取证读取 |

### 3.2 数据分类分级与处理要求

| 级别 | 定义 | 本产品数据 | 落盘要求 | 日志要求 | 传输要求 |
|---|---|---|---|---|---|
| L4 绝密 | 泄露即造成直接经济损失或可被直接冒用 | AI API Key（A-01） | 仅 CredMan/DPAPI，禁止明文落盘 | 任何级别都禁止出现，含脱敏后的部分片段之外的形态 | 仅 HTTPS 发往供应商；仅 loopback 明文 HTTP 从渲染进程到 Java |
| L3 机密 | 用户私密内容 | 提示词/回答（A-03）、本地令牌（A-02） | 令牌永不落盘；提示词按产品功能落 DB | 令牌禁止；提示词默认禁止 | 令牌经 loopback 头传输；提示词经 loopback → HTTPS |
| L2 内部 | 泄露影响有限但不应外泄 | 数据库（A-04）、日志（A-05）、provider 配置（A-07） | 用户目录 ACL | 脱敏后允许 | loopback |
| L1 公开 | 可公开 | 版本号、`/health` 状态、产品名、错误码枚举 | 不限 | 允许 | 不限 |

### 3.3 密钥与令牌的"禁止出现位置"清单

以下位置**任何情况下**都不得出现 A-01 明文或 A-02 明文；代码评审与安全测试以此清单为准：

1. 渲染进程的 `localStorage` / `sessionStorage` / `IndexedDB` / `document.cookie`（基线 §10：不使用 localStorage 保存任何密钥）。
2. preload / 渲染进程的任何持久化文件、`window.icp` 返回值中的 AI Key 字段。
3. Electron 主进程内存中的 AI Key（主进程只转发请求与令牌，不解密凭据）。
4. SQLite 数据库任何列（含 `ai_provider.credential_ref`、`extra_headers`、`ai_call_log.error_message`）。
5. `main.log`、`server.log`、Electron crash dump、console 输出、DevTools 面板。
6. 错误响应 `error.message`/`error.details`、异常堆栈、`traceId` 关联字段。
7. 安装包内的配置文件、`.env`、构建脚本、CI 日志。
8. 剪贴板历史（应用不得自动把 Key 复制到剪贴板）。
9. 窗口标题、托盘提示、通知文案、关于页。
10. 遥测/崩溃上报（V0.1 无任何外发遥测；如未来引入须先过 ADR 与本文档更新）。

> 设计补充：`ai_provider.credential_ref` 仅记录凭据后端标识（`wincred` / `dpapi`）与定位信息，**不得**存储密钥本体、密文、DPAPI blob 或掩码之外的任何片段；`key_hint` 只存末 4 位。

> 设计补充：`ai_provider.extra_headers` 只允许存放**非密**头部（如业务标识、版本类头）。`Authorization`、`x-api-key`、`x-goog-api-key`、`api-key` 等鉴权头一律由 AI 适配器在发请求时用 `CredentialService` 解析出的 Key 注入，**禁止**经 `extra_headers` 或用户配置传入；`extra_headers` 的 JSON 值中不得出现 Key 或 Key 片段，DB 任何列都不得出现明文 Key（服务端校验规则见 §7.4）。

---

## 4. 威胁模型

### 4.1 方法与攻击者画像

采用 STRIDE 分类法，结合本产品"单机单用户、无云端"的部署形态，识别以下攻击者：

| 画像 | 能力 | 典型动机 | 是否在防御范围 |
|---|---|---|---|
| P1 同机其他标准用户 | 无法读取当前用户 `%APPDATA%`/CredMan；可扫描 127.0.0.1 端口 | 好奇、越权使用 | 是（G-02、A-03） |
| P2 同用户恶意进程 | 可读环境变量、用户目录、运行期内存；可绑定端口、可注入 | 窃取 Key/会话、植入后门 | **部分**（G-01/G-02 可挡非内存路径；内存路径为残余风险） |
| P3 恶意网页/被投毒的 AI 输出 | 可向 AI 输出注入 Markdown/HTML/链接；可诱导用户点击 | XSS 窃取令牌、钓鱼 | 是（G-03、§9） |
| P4 供应链投毒者 | 可污染 npm/Maven 包、Electron/JDK 下载、构建脚本 | 植入后门 | 降低概率（锁版 + 校验 + 审查），不能完全消除 |
| P5 安装包篡改者 | 分发被篡改的 setup.exe | 大规模植入 | 降低概率（SHA-256 + 官方渠道），未签名无法自证 |
| P6 屏幕共享旁观者 | 看到应用窗口内容 | 发现 AI 辅助 | **产品边界**：不做窗口隐藏；仅要求用户可知、可控（§12） |
| P7 物理接触者 | 接触设备、可离线读取磁盘 | 取证/窃密 | 范围外（建议用户启用 BitLocker） |

### 4.2 STRIDE 简表

| 类别 | 场景 | 影响 | 缓解（落地位置） | 残余风险 |
|---|---|---|---|---|
| **S**poofing 身份伪造 | 其他进程/网页伪造"渲染进程"调用本地 API；或伪造 AI 供应商端点响应 | 越权读写配置、泄露会话、把 Key 发往攻击者端点 | 32B 每启动及后端重启轮换令牌 + 常量时间比较（§7.2）；仅 127.0.0.1（§7.1）；Origin 校验（§7.3）；HTTPS 证书校验与固定 `base_url` 白名单（§7.5）；外链白名单（§8.5） | 同用户恶意进程可读环境变量拿到令牌；`base_url` 被改指向攻击者时为"合法供应商端点"形态（用户可见但可能不察） |
| **T**ampering 篡改 | 篡改 DB 中 `ai_provider.base_url`/`extra_headers`；篡改 `window-state.json`；篡改安装目录内 `app.jar`/JRE | 流量劫持、配置污染、代码执行 | 用户目录 ACL；IPC/API 参数校验（§8.3）；卸载重装与 SHA-256 校验（§11.6）；`asar` 打包（§8.9） | 同用户可改用户目录文件（无签名校验运行期完整性）；V0.1 不做运行期自校验 |
| **R**epudiation 抵赖 | 用户否认使用 AI 辅助；无审计记录 | 合规争议 | 产品本身不提供"隐藏使用"能力（§12）；本地 `ai_call_log` 记录调用元数据可供用户自查 | 本地日志可被用户删除/修改，不构成审计证据（本产品不承诺审计） |
| **I**nformation Disclosure 信息泄露 | 本地恶意进程读 Key；XSS 窃取令牌；日志泄露；端口被其他进程访问；屏幕共享暴露 | Key 被盗用、会话内容泄露、费用损失 | 密钥生命周期（§5）；CredMan/DPAPI（§6）；CSP + DOMPurify（§8.7、§9.1）；日志脱敏（§10）；127.0.0.1 + 令牌（§7） | 内存 dump、管理员权限、屏幕共享（产品边界，见 T-07） |
| **D**enial of Service 拒绝服务 | 恶意进程抢占端口；伪造 `/admin/shutdown`；大量请求打满后端 | 应用无法启动/被关闭 | 端口回退 18766–18774（§7.1）；shutdown 需令牌（§7.6）；单实例锁 | 同用户进程可占满 18765–18774 全部端口 → 启动失败并提示（可恢复）；同用户可强行结束进程（无解） |
| **E**levation of Privilege 提权 | 渲染进程通过 XSS 取得 Node/OS 能力；依赖包 postinstall 执行任意命令 | 完全控制本机 | `sandbox:true`/`nodeIntegration:false`/`contextIsolation:true`（§8.1）；preload 白名单（§8.2）；IPC 校验（§8.3）；依赖锁版与安装脚本策略（§11.2）；无本地编译原生模块（§11.4） | 供应链 0day 无法完全排除；Electron/Chromium 漏洞依赖升级 |

### 4.3 重点威胁详析

#### T-01 本地恶意进程读取 AI Key

- **场景**：同用户恶意程序（木马、盗号脚本、被投毒的"面试辅助工具"）在应用运行期间读取 `%APPDATA%\InterviewCopilot`、环境变量 `ICP_LOCAL_TOKEN`，或附加/注入 Java 进程读取内存。
- **攻击路径**：
  1. 直接读 `secrets\<providerCode>.bin` → 受 DPAPI 用户级保护，无法直接解密（需同用户身份调用 `CryptUnprotectData`，可行）；
  2. 枚举当前用户 CredMan 中 `InterviewCopilot:ai-provider:*` → 同用户进程可 `credRead` 取得明文（Windows 设计使然）；
  3. 读环境变量拿令牌 → 调本地 API 读取 provider 列表（只有 `keyHint`，拿不到 Key）或发起问答消耗额度；
  4. 附加 Java 进程 dump 堆内存 → 取得解密瞬间的明文 Key。
- **影响**：Key 被冒用产生费用；若 Key 复用其他服务则横向扩散。
- **缓解**：
  - Key 不进入渲染进程/主进程/DB/日志（§5.4），压缩可窃取面到"Java 内存 + 当前用户凭据存储"。
  - 使用 CredMan 而非明文文件，至少使离线读取（拷走磁盘/DB 文件）无法取得 Key。
  - 发送前才解密、用后不缓存（§5.6），缩小内存驻留窗口（基线 §8：可缓存 ≤5 min 并支持失效，默认不缓存）。
  - 令牌每次启动及 Java 后端崩溃重启轮换，进程退出即失效（§7.2），限制"运行期横向调用"窗口。
  - 设置页展示最近保存时间与 `keyHint`，便于用户发现异常（设计补充）。
- **残余风险**：同用户恶意进程（P2）与管理员（P7）仍可读内存或调用 DPAPI/CredMan 解密。**无法在纯用户态消除**。风险接受见 §4.4。
- **验证**：ST-001、ST-002、ST-025、ST-026、ST-028。

#### T-02 XSS 窃取本地令牌

- **场景**：AI 返回的 Markdown 含 `<img src=x onerror=…>`、`<script>`、`<iframe>`、SVG 事件、`javascript:` 链接；或用户输入的会话标题/提示词被渲染为 HTML。
- **攻击路径**：恶意 HTML 在渲染进程执行 → 通过 `window.icp.backend.getEndpoint()` 取得 `apiBase` 与 `token` → 以同源 loopback 请求读取会话/历史、修改配置、发起问答；若 preload 暴露面过大甚至可达 Node。
- **影响**：会话内容泄露、配置被改、令牌在应用运行期内被滥用。
- **缓解**：
  - `markdown-it` 配置 `html:false`，从源头不把 HTML 当标签渲染（§9.1）。
  - 渲染前必须 `DOMPurify.sanitize`，且 `v-html` 只接净化结果（基线 §9.6 强制）。
  - CSP `script-src 'self'`，禁内联脚本与远程脚本；`object-src 'none'`、`frame-src 'none'`、`base-uri 'none'`（§8.7）。
  - 链接协议白名单 + 外链二次确认，点击不直接导航（§8.5、§9.2）。
  - `sandbox:true`、`contextIsolation:true`、`nodeIntegration:false`，即使 XSS 也不能直接要求 Node 能力（§8.1）。
  - preload 仅暴露 §5 白名单方法，`window.icp` 不含 `ipcRenderer`、`require`、`process`（§8.2）。
  - 令牌仅存于渲染进程内存，不写 localStorage（§3.3），XSS 载荷无法在重启后继续利用。
- **残余风险**：DOMPurify 0day、Electron/Chromium 0day 可绕过；渲染进程内存被 dump 时令牌可见。通过依赖升级与最小暴露面控制。
- **验证**：ST-017、ST-018、ST-019、ST-022、ST-023。

#### T-03 其他网页/进程访问本地端口

- **场景**：
  1. 用户在浏览器打开任意网页，网页 JS 向 `http://127.0.0.1:18765/api/v1/...` 发起请求（DNS rebinding 或直接跨域 fetch）。
  2. 同机其他用户/进程探测端口，尝试无令牌调用。
  3. 恶意进程抢占 18765，冒充后端接收渲染进程请求（端口劫持）。
- **攻击路径**：
  1. 浏览器跨域请求：无 `X-ICP-Token` 自定义头时被 401；带 `Origin` 时被 CORS/Origin 校验拒绝；预检（OPTIONS）不通过。
  2. 端口劫持：渲染进程在请求前从 preload 取 `apiBase`（由主进程在 spawn 成功后确定），但若攻击者在主进程选定端口前已占用并在其"监听成功"后接管——攻击者需先于应用绑定端口；应用 side 无法完全排除。
  3. DNS rebinding：攻击者域名解析到 127.0.0.1，浏览器以攻击者 Origin 发起请求；仍受令牌 + Origin 校验限制。
- **影响**：若绕过则泄露会话/配置、消耗 AI 额度；端口劫持可窃取令牌并冒充后端返回恶意内容（进一步被净化拦截）。
- **缓解**：
  - 仅绑定 `127.0.0.1`，不对 LAN 暴露（§7.1）。
  - 所有 `/api/**`（除 `GET /health`）强制 `X-ICP-Token`，失败 401；令牌 32B 随机、每启动及后端重启轮换、常量时间比较（§7.2）。
  - CORS 允许列表仅 dev `http://localhost:5173` 与 prod `Origin: null`（file://），其余拒绝；`OPTIONS` 预检同样校验（§7.3）。
  - 端口占用即回退（18765 → 18766–18774），不降级到"任意可用端口"（§7.5）。
  - 前端 SSE/HTTP 一律带令牌；后端不信任 `Origin` 之外的任何来源。
- **残余风险**：同用户恶意进程可读环境变量获得令牌，从而合法调用本地 API（等价于用户本人）；浏览器内恶意页面因拿不到令牌且 Origin 不符而受限；端口被同用户进程抢占后应用回退，攻击者无法获知新端口（除扫描），但若扫描到并劫持监听，需依赖令牌与响应签名（无签名，属残余）。
- **验证**：ST-007、ST-008、ST-009、ST-010、ST-011、ST-012。

#### T-04 日志泄露

- **场景**：异常堆栈/调试日志打印了 `Authorization: Bearer sk-…` 或 `X-ICP-Token`；用户把 `logs/` 目录打包发给客服/贴到 issue；日志被同机其他程序读取。
- **攻击路径**：Key/令牌/提示词随日志落盘 → 被读取或误共享。
- **影响**：等同 A-01/A-02/A-03 泄露。
- **缓解**：
  - 统一脱敏（§10.2）：`sk-*`、`Bearer *`、`x-api-key` 值、`x-goog-api-key`、`X-ICP-Token`、64 位十六进制令牌、`C:\Users\<用户名>` 路径。
  - 默认不记录提示词/回答（`privacy.logPromptContent=false`）。
  - 日志级别默认 INFO；上游原始报文不直接透传到日志与响应（基线 §7.4：需脱敏）。
  - 日志目录在用户 `%APPDATA%` 下，受用户 ACL 保护；设置页提供"打开日志目录"与"清空日志"。
- **残余风险**：脱敏规则可能漏掉新格式（如未来新供应商的鉴权头名），需随供应商接入更新规则；用户主动分享日志仍可能泄露非敏感上下文。
- **验证**：ST-005、ST-006、ST-031。

#### T-05 供应链投毒

- **场景**：npm 包被投毒（恶意 postinstall、仿冒包名）、Maven 依赖被替换、Electron/JDK 二进制下载被劫持、构建机被污染。
- **攻击路径**：`npm install` 执行恶意脚本 → 读取用户目录/CredMan/环境变量；或打包产物含后门。
- **影响**：完全控制本机，A-01/A-02/A-03 全部失守。
- **缓解**：
  - `package-lock.json` 提交且 CI/构建使用 `npm ci`（基线 §9.9）；所有包精确版本（无 `^`/`~`）。
  - Maven 版本全部显式或 BOM 托管；提交 `mvnw` 与 `maven-wrapper.properties`（锁 3.10.0）。
  - 禁止引入来源不明的原生模块；本机无 VS Build Tools，进一步限制"需本地编译"的包（基线 §1/§9.9）。
  - 安装脚本策略：`postinstall` 仅允许已知必要包（Electron 二进制下载等），新增需评审（§11.2）。
  - 二进制下载校验：Electron 使用官方 `SHASUMS256.txt` 校验；Temurin 使用官方 SHA-256/GPG；jlink 使用基线 §1 实测安装的 Temurin 21.0.12.1（§11.5）。
  - 构建产物发布 SHA-256 校验和（§11.6）。
- **残余风险**：锁文件内的包被上游"同版本重发"投毒无法靠版本号防御（需完整性/审计）；依赖 0day。
- **验证**：ST-029、ST-032；依赖审查清单见 §11。

#### T-06 安装包篡改

- **场景**：攻击者分发被植入后门的 `InterviewCopilot-0.1.0-x64-setup.exe`；或篡改安装目录中的 `resources/server/app.jar`、内置 JRE。
- **攻击路径**：用户下载并运行 → 后门随应用启动 → 窃取 Key/令牌/会话。
- **影响**：与 T-05 相同，且更具针对性。
- **缓解**：
  - 发布页同时发布安装包 SHA-256（`Get-FileHash -Algorithm SHA256` 校验步骤写入 DEPLOYMENT.md）。
  - 仅从官方发布页下载；文档明确"不要使用第三方网盘/破解版"。
  - 未签名安装包必须提示 SmartScreen 风险（ADR-011、§9.9）。
  - NSIS per-user 安装（`perMachine=false`），不请求管理员权限，降低提权面。
  - `asar:true`，主进程日志目录在 asar 外；`extraResources` 仅映射 `server/app.jar` 与 `runtime/**`（§11）。
- **残余风险**：无代码签名，无法靠系统机制自证来源；用户跳过 SHA-256 校验即失去最后一道防线；安装目录内文件可被同用户替换（无运行期完整性校验）。
- **验证**：ST-029，以及 §11.7 的发布检查单。

#### T-07 屏幕共享/录屏误暴露（产品边界）

- **场景**：用户在视频面试、在线笔试中共享屏幕，应用窗口（主窗口/悬浮窗）被对方看到，从而暴露"正在使用 AI 辅助"。
- **攻击路径**：非攻击者主动利用，而是**产品能力边界**问题：技术上可用 `setContentProtection(true)`/`SetWindowDisplayAffinity(WDA_EXCLUDEFROMCAPTURE)` 让窗口对录屏不可见，但这正是基线 §0 永久禁止的能力。
- **影响**：若实现隐藏能力 → 违反产品红线，构成"规避监考/欺骗考官"，法律与品牌风险极高；若不实现 → 用户可能因误操作在未获允许的场景暴露，属用户责任，产品通过可见性与提示降低误用。
- **缓解**（合规方向，而非隐藏）：
  - **明确不实现**窗口对录屏/共享隐藏（§12.1）；代码评审对 `setContentProtection`、`SetWindowDisplayAffinity` 一律拒绝合并。
  - 窗口标题/工具栏常显产品名与"AI 辅助"标识（§12.3），用户与旁观者均可感知。
  - 首次使用与关于页提示"仅在面试方明确允许 AI 辅助时使用"。
  - 悬浮窗始终可由用户用快捷键显示/隐藏（`CommandOrControl+Shift+Space`），且托盘可见、无"幽灵模式"。
- **残余风险**：用户仍在未获允许的场合使用并共享屏幕 —— 这是使用场景合规问题，产品不提供任何规避能力，风险由用户承担并在文档/UI 声明。
- **验证**：ST-030（禁用 API 扫描）、§14 红线验收项。

### 4.4 风险登记与接受

| 风险 ID | 描述 | 等级 | 处置 | 状态 | 接受人（占位） |
|---|---|---|---|---|---|
| R-01 | 同用户恶意进程/管理员可读取 Java 内存或调用 DPAPI/CredMan 解密 Key | 高 | 接受（用户态无法消除）；通过最小暴露面与轮换令牌降低 | 已接受 | 技术负责人 |
| R-02 | 本地令牌下发到渲染进程，XSS 理论可窃取 | 中 | 缓解（DOMPurify + CSP + sandbox）；残余接受 | 已接受 | 技术负责人 |
| R-03 | 安装包未签名，SmartScreen 提示，用户可能跳过校验 | 中 | 缓解（SHA-256 + 文档 + 官方渠道）；V0.2 评估签名 | 已接受（ADR-011） | 技术负责人 |
| R-04 | 端口被同用户恶意进程抢占并伪装后端 | 低 | 缓解（令牌 + Origin + 端口回退）；接受 | 已接受 | 技术负责人 |
| R-05 | 依赖供应链 0day | 中 | 缓解（锁版、npm ci、审查、及时升级） | 已接受 | 技术负责人 |
| R-06 | 屏幕共享暴露窗口内容（产品边界） | 中 | 不实现隐藏（红线）；通过可见性标识与文档提示降低误用 | 已接受 | 产品负责人 |
| R-07 | 用户数据（提示词/回答）明文存于 DB，依赖 OS 用户隔离 | 中 | 缓解（ACL + 不写日志 + 卸载说明）；建议用户启用 BitLocker | 已接受 | 技术负责人 |

> 设计补充：R-01/R-02/R-04 的残余风险须在发布说明（CHANGELOG/DEPLOYMENT）中以"已知限制"形式向用户披露，不得隐瞒。

---

## 5. 密钥生命周期管理

### 5.1 生命周期状态机

```mermaid
stateDiagram-v2
    [*] --> NOT_CONFIGURED: 内置供应商种子（credential_ref/key_hint 为空）
    NOT_CONFIGURED --> SAVING: 用户在设置页录入 Key
    SAVING --> STORED: credWrite 成功（CredMan）
    SAVING --> FALLBACK_STORED: CredMan 不可用且用户同意降级
    SAVING --> NOT_CONFIGURED: 写入失败（CONFIG_CREDENTIAL_WRITE_FAILED）
    STORED --> IN_USE: 发请求前 credRead 解密（仅 Java 内存）
    FALLBACK_STORED --> IN_USE: CryptUnprotectData 解密（仅 Java 内存）
    IN_USE --> STORED: 请求结束，丢弃明文引用
    STORED --> STORED: 更新 Key（覆盖写）
    FALLBACK_STORED --> STORED: 更新并迁回 CredMan
    STORED --> DELETED: 删除供应商 / 清除凭据
    FALLBACK_STORED --> DELETED: 删除 .bin 文件
    DELETED --> [*]
    STORED --> STORED: 启动时孤儿凭据清理（仅本产品前缀）
```

### 5.2 全链路时序（录入 → 加密存储 → 使用 → 更新 → 删除）

```mermaid
sequenceDiagram
    autonumber
    actor U as 用户
    participant R as 渲染进程（设置页）
    participant M as Electron 主进程
    participant J as Java 后端 ProviderController
    participant CS as CredentialService
    participant WCM as WindowsCredentialManager（JNA）
    participant OS as Windows CredMan / DPAPI
    participant AD as AI 适配器
    participant AI as AI 供应商（HTTPS）

    Note over U,R: 阶段 1：录入（明文仅出现在用户输入端）
    U->>R: 输入 API Key（密码框，不回显完整值）
    R->>R: 收集 {providerCode, apiKey, baseUrl, ...}
    R->>J: POST /api/v1/providers（X-ICP-Token，body 含 apiKey）
    Note right of R: 渲染进程不持久化 apiKey，不写 console/localStorage

    Note over J,OS: 阶段 2：加密存储
    J->>CS: saveCredential(providerCode, apiKey)
    CS->>WCM: credWrite(target, CRED_TYPE_GENERIC, Persist.LOCAL_MACHINE, username=interview-copilot)
    WCM->>OS: CredWriteW(...)
    alt 写入成功
        OS-->>WCM: ERROR_SUCCESS
        WCM-->>CS: 成功
        CS-->>J: credential_ref=wincred, keyHint=末4位
        J->>J: 事务内更新 ai_provider（只存 credential_ref/key_hint）
        J-->>R: 201 {id, hasCredential:true, keyHint:"****abcd"}
        Note right of J: 明文 Key 在 CS 方法返回后不再被引用；不缓存
    else CredMan 不可用 / 写入失败
        CS->>CS: 映射错误码（§6.4）
        CS-->>J: CONFIG_CREDENTIAL_WRITE_FAILED（或降级可选）
        J-->>R: 500 + 中文提示（不含 Key/原始错误报文）
    end

    Note over U,AI: 阶段 3：使用（解密只发生在 Java 进程内）
    U->>R: 发送问题
    R->>J: POST /api/v1/chat/completions（SSE，X-ICP-Token）
    J->>CS: resolve(providerId) → 需要明文
    CS->>WCM: credRead(target, CRED_TYPE_GENERIC)
    WCM->>OS: CredReadW(...)
    OS-->>WCM: 返回 Credential blob（仅当前用户）
    WCM-->>CS: 明文 key（Java 进程内存）
    CS-->>J: ProviderRuntimeConfig（含 key，短生命周期）
    J->>AD: streamChat(cfg, req, sink)
    AD->>AI: POST {baseUrl}/chat/completions（Authorization: Bearer <key>，HTTPS）
    AI-->>AD: SSE 流
    AD-->>J: TextDelta / ReasoningDelta / Usage
    J-->>R: SSE 事件（start/delta/usage/done）
    Note right of J: 请求结束（含取消/异常）后 ProviderRuntimeConfig 不再可达；<br/>异常路径禁止把 key 写入 message/日志

    Note over U,J: 阶段 4：更新
    U->>R: 在供应商编辑页输入新 Key（留空=不修改）
    R->>J: PUT /api/v1/providers/{id}（apiKey 非空）
    J->>CS: saveCredential(providerCode, newKey)（覆盖同一 target）
    CS->>WCM: credWrite（覆盖语义，last-write-wins）
    WCM->>OS: CredWriteW
    J->>J: 更新 key_hint（末 4 位）
    J-->>R: 200 {hasCredential:true, keyHint:"****wxyz"}

    Note over U,OS: 阶段 5：删除
    U->>R: 删除供应商 / "清除凭据"
    R->>J: DELETE /api/v1/providers/{id}
    J->>CS: deleteCredential(providerCode)
    CS->>WCM: credDelete(target, CRED_TYPE_GENERIC)
    WCM->>OS: CredDeleteW(...)
    alt 删除成功
        OS-->>WCM: ERROR_SUCCESS
        J->>J: 事务删除 ai_provider（级联 ai_model）
        J-->>R: 200 {ok:true}
    else 删除失败
        CS-->>J: CONFIG_CREDENTIAL_DELETE_FAILED
        J-->>R: 500 + 提示；DB 侧不提交删除（避免"Key 残留但配置已删"）
        Note right of J: 记录待清理项（仅 providerCode），下次启动重试
    end
```

### 5.3 各阶段控制要求

| 阶段 | 触发 | 明文所在 | 持久化形态 | 失败处理 | 关联错误码 |
|---|---|---|---|---|---|
| 录入 | 用户在供应商页/引导页填写 Key | 渲染进程输入框（瞬时）+ 请求 body（loopback 内存） | 无 | 前端校验格式（非空、长度上限），不把 Key 回显到页面/控制台 | `COMMON_VALIDATION_FAILED` |
| 加密存储 | `POST /providers` 或 `PUT /providers/{id}` 且 `apiKey` 非空 | Java 进程内存（`CredentialService` 内） | CredMan target（主）/ DPAPI `.bin`（降级） | 返回 `CONFIG_CREDENTIAL_WRITE_FAILED`；不修改 DB 中的 `key_hint` | `CONFIG_CREDENTIAL_WRITE_FAILED` |
| 使用 | `POST /chat/completions`、`POST /providers/{id}/test`、`POST /providers/{id}/models/sync` | Java 进程内存（解密后 ≤ 请求生命周期） | 无 | 缺凭据 → `CONFIG_KEY_UNAVAILABLE`（409）；上游 401/403 → `AI_PROVIDER_AUTH_FAILED`（502） | `CONFIG_KEY_UNAVAILABLE`、`AI_PROVIDER_AUTH_FAILED` |
| 更新 | `PUT /providers/{id}` 且 `apiKey` 非空 | Java 进程内存 | 覆盖同 target | 写失败保留旧凭据并提示；`key_hint` 不变 | `CONFIG_CREDENTIAL_WRITE_FAILED` |
| 删除 | `DELETE /providers/{id}`、清除凭据入口 | 无 | 删除 target / 删除 `.bin` | 失败返回 `CONFIG_CREDENTIAL_DELETE_FAILED`，DB 不删并登记重试 | `CONFIG_CREDENTIAL_DELETE_FAILED` |

### 5.4 明文边界（唯一允许的三处）

| 位置 | 允许形态 | 生命周期 | 约束 |
|---|---|---|---|
| (a) 用户输入端 | 渲染进程密码输入框内的瞬时值 | 用户输入到 POST 完成 | 不写入 `localStorage`/Pinia 持久化/URL/剪贴板；离开页面即清空；页面不得展示完整值（仅掩码） |
| (b) Java 进程内存 | `CredentialService` 解密后的字符串/字节，装入 `ProviderRuntimeConfig` | 从"发请求前"到"请求结束/取消/异常" | 不缓存（默认）；不进入日志、异常 message、`toString()`、`traceId` 关联字段；不上报遥测 |
| (c) Windows Credential Manager / DPAPI | `CRED_TYPE_GENERIC` 凭据条目 / DPAPI 加密 blob | 持久 | target 固定前缀；用户名 `interview-copilot`；DPAPI 用户级、写 `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin` |

**明确无明文的位置**：渲染进程（除输入瞬时值）、Electron 主进程、SQLite 数据库、日志文件、IPC 通道、SSE 流、`window-state.json`、剪贴板、安装包。

### 5.5 GET 接口契约（永不含明文）

`GET /api/v1/providers`、`GET /api/v1/providers/{id}` 返回的凭据相关字段**仅**为：

| 字段 | 类型 | 说明 | 示例 |
|---|---|---|---|
| `hasCredential` | boolean | 是否已保存可用凭据 | `true` |
| `keyHint` | string \| null | 末 4 位提示；Key 长度 < 8 时为 `null`；未配置为 `null` | `"a1b2"`（界面展示为 `****a1b2`） |

> 设计补充：`keyHint` 的生成规则为"仅当 Key 长度 ≥ 8 时取末 4 位；否则返回 `null` 且 `hasCredential` 仍可为 `true`"，禁止在 `keyHint` 中携带前缀、长度、供应商特征等可辅助猜测的信息。`POST/PUT` 的响应同样只返回上述两个字段（基线 §7.1："服务端写 CredMan 后返回掩码信息"）。

### 5.6 内存处理规范

1. 解密得到的 Key 只在 `CredentialService.resolve()` → `AiProtocolAdapter` 的调用链内传递；默认不缓存；如启用缓存（基线 §8 允许 ≤5 min），必须提供 `invalidate(providerCode)` 并在供应商更新/删除/测试失败时立即失效。
2. 禁止把 Key 拼进任何日志语句、异常 message、`BusinessException.details`、`traceId` 之外的调试输出；适配器异常转换时只保留错误码与 HTTP 状态。
3. 禁止实现 `toString()` 打印 `ProviderRuntimeConfig` 的 Key 字段；如必须序列化，显式屏蔽该字段（评审检查点）。
4. 请求结束（含 `SseEmitter` 完成/超时/客户端断开）后不再持有 `ProviderRuntimeConfig` 引用；不放入 Spring 单例字段、静态缓存、`ThreadLocal` 长期驻留。
5. **残余风险告知**：Java 堆可被同用户进程/管理员通过调试器或 dump 读取，String 不可主动擦除；本产品不承诺内存级防护（见 R-01）。

---

## 6. Windows Credential Manager 实现

### 6.1 目标命名与常量

| 项 | 取值 | 说明 |
|---|---|---|
| 凭据类型 | `CRED_TYPE_GENERIC`（Win32 值 1） | 通用凭据，适合存放 API Key 字符串 |
| 持久化 | `Persist.LOCAL_MACHINE`（Win32 `CRED_PERSIST_LOCAL_MACHINE`，值 2） | 保存在本机，不随漫游配置文件同步；仅当前用户可访问 |
| target | `InterviewCopilot:ai-provider:<providerCode>` | `<providerCode>` 为 `ai_provider.code`（如 `openai`、`deepseek`、`anthropic`、`gemini`、`openai-compatible`） |
| 用户名 | `interview-copilot` | 固定值；不写用户 Windows 账户名，避免身份信息进入凭据库 |
| 注释/描述 | 建议 `Interview Copilot AI provider credential` | 不含 provider 名称以外的敏感信息；不含 Key 片段（设计补充） |
| blob | UTF-8 编码的 Key 字节 | 不额外加自定义加密层（CredMan 自身保护）；长度上限按 Win32 `CRED_MAX_CREDENTIAL_BLOB_SIZE`（5×512 字节）校验 |
| 访问范围 | 当前 Windows 用户 | 其他标准用户不可见；管理员可读取（Windows 设计） |

### 6.2 JNA 调用封装

| 操作 | JNA 入口（基线 §9.2 指定） | 关键参数 | 返回/异常 | 封装要点 |
|---|---|---|---|---|
| 读取 | `Advapi32Util.credRead(target, CRED_TYPE_GENERIC, 0)` | target、类型、flags=0 | 成功返回凭据（含明文 blob）；失败抛 `Win32Exception`（错误码见 §6.4） | 只允许 `CredentialService.resolve()` 调用；结果不缓存、不外传 |
| 写入 | `Advapi32Util.credWrite(credential, 0)` | 构造 `Credential`：type/target/username/credentialBlob/persist | 失败抛 `Win32Exception` | 覆盖写；写入前校验 target 前缀必须是 `InterviewCopilot:ai-provider:`；blob 用后清零引用 |
| 删除 | `Advapi32Util.credDelete(target, CRED_TYPE_GENERIC, 0)` | target、类型 | 未找到（`ERROR_NOT_FOUND`）视为"已删除"幂等成功；其他错误映射失败 | 删除后再读一次确认；失败登记重试（§6.5） |
| 平台约束 | `Platform.isWindows()` | — | 非 Windows 直接判定不可用 | V0.1 仅 Windows；其他平台不进入此分支 |

> 设计补充：JNA 调用统一封装在 `WindowsCredentialManager` 一个类内，`CredentialService` 不直接依赖 JNA 类型；所有 `Win32Exception` 在此层转换为内部枚举（成功 / 不存在 / 不可用 / 拒绝访问 / 其他），向上只暴露 `CONFIG_CREDENTIAL_*` 错误码，避免 Windows 原始错误文本进入响应与日志。

### 6.3 读 / 写 / 删流程

**写入（保存/更新）**

1. `CredentialService.saveCredential(providerCode, apiKey)` 校验：`providerCode` 非空且匹配 `[a-z0-9-]{1,64}`；`apiKey` 去首尾空白后非空、长度 ≤ 4096（设计补充，超过直接 400）。
2. 检查 CredMan 可用性（`WindowsCredentialManager.isAvailable()`）；不可用 → 走降级决策（§6.6）。
3. 组 target = `InterviewCopilot:ai-provider:<providerCode>`，`credWrite`；成功视为覆盖。
4. 写成功后才在 DB 事务内更新 `ai_provider.credential_ref='wincred'`、`key_hint`（生成规则见 §5.5）；写 DB 失败则尽力 `credDelete` 回滚（设计补充）。
5. 返回 `hasCredential/keyHint`，不返回任何 Key 片段之外的形态。

**读取（使用）**

1. `ChatService`/`ProviderService` 在真正需要发请求前调用 `resolve(providerId)`。
2. `CredentialService` 查 `ai_provider` 行 → 取 `code` 与 `credential_ref`。
3. `wincred` → `credRead`；`dpapi` → 读取并 `CryptUnprotectData`（§6.7）。
4. 未找到凭据 → 抛 `CONFIG_KEY_UNAVAILABLE`（409），提示"请先在供应商设置中填写 API Key"。
5. 构造 `ProviderRuntimeConfig`，交给适配器；方法返回后不保留引用。

**删除**

1. `CredentialService.deleteCredential(providerCode)` → `credDelete`。
2. `ERROR_NOT_FOUND` 视为成功（幂等）；`CredMan 不可用` → 若存在 DPAPI `.bin` 则删除 `.bin`；若两者都没有 → 成功。
3. 成功后才删除 DB 行（`ai_provider`，级联 `ai_model`）；DB 删除失败不影响凭据已删的事实，需在响应中提示"配置删除失败，请重试"（设计补充）。
4. 失败返回 `CONFIG_CREDENTIAL_DELETE_FAILED`，并在 `app_setting` 或内存队列登记待清理 `providerCode`（不存 Key），下次启动重试（设计补充：清理任务仅删除本产品 target 前缀下的孤儿凭据）。

### 6.4 错误码映射

| 场景 | Windows 错误（示例） | 内部判定 | 对外 ErrorCode | HTTP | 用户提示（中文，不含原始报文） |
|---|---|---|---|---|---|
| 读取时凭据不存在 | `ERROR_NOT_FOUND`（1168） | NOT_FOUND | `CONFIG_KEY_UNAVAILABLE` | 409 | 该供应商尚未配置 API Key，请先在设置中填写 |
| 删除时凭据不存在 | `ERROR_NOT_FOUND`（1168） | NOT_FOUND | 视为成功 | 200 | —（幂等） |
| CredMan 服务/会话不可用 | `ERROR_NO_SUCH_LOGON_SESSION`（1312） | UNAVAILABLE | `CONFIG_CREDENTIAL_WRITE_FAILED` | 500 | 系统凭据管理器当前不可用，请稍后重试或检查 Windows 账户状态 |
| 权限不足 | `ERROR_ACCESS_DENIED`（5） | DENIED | `CONFIG_CREDENTIAL_WRITE_FAILED` | 500 | 无权写入系统凭据管理器，请以当前用户正常会话运行应用 |
| 参数/长度非法 | `ERROR_INVALID_PARAMETER`（87）、`ERROR_INVALID_FLAGS`（1004） | INVALID | `CONFIG_CREDENTIAL_WRITE_FAILED` | 500 | 该 API Key 无法保存（格式或长度不合法） |
| blob 超限 | `ERROR_INSUFFICIENT_BUFFER`（122）等 | TOO_LARGE | `CONFIG_CREDENTIAL_WRITE_FAILED` | 500 | API Key 过长，无法保存 |
| 删除失败（非不存在） | `ERROR_ACCESS_DENIED` 等 | FAILED | `CONFIG_CREDENTIAL_DELETE_FAILED` | 500 | 删除凭据失败，请重试；若持续失败请打开日志目录反馈 |
| DPAPI 加密失败 | `CryptProtectData` 返回 FALSE，`GetLastError` | FALLBACK_FAILED | `CONFIG_CREDENTIAL_WRITE_FAILED` | 500 | 系统加密接口不可用，无法保存 API Key |
| DPAPI 解密失败（blob 损坏/用户变化） | `CryptUnprotectData` 返回 FALSE | FALLBACK_CORRUPT | `CONFIG_KEY_UNAVAILABLE` | 409 | 已保存的凭据无法解密，请重新填写 API Key |

> 设计补充：Win32 错误码仅进入 DEBUG 级日志且只记录整数码与映射名（不记录 blob/Key）；用户可见文案统一走错误码→中文映射表（基线 §7.4 原则）。上表未列错误一律归 `CONFIG_CREDENTIAL_WRITE_FAILED`/`CONFIG_CREDENTIAL_DELETE_FAILED`，禁止新增未登记的对外错误码。

### 6.5 并发与凭据清理

1. **并发写**：同一 `providerCode` 的写入/删除在单实例后端内以进程内锁串行（按 code 分锁）；`credWrite` 覆盖语义为 last-write-wins，锁用于避免"删除与写回交错"导致凭据复活。
2. **多用户/多实例**：单实例锁 + per-user 安装为默认形态；如用户复制数据目录到另一账户，DPAPI `.bin` 将无法解密（用户级），表现为 `CONFIG_KEY_UNAVAILABLE`，需重新填写 Key（符合预期，无泄露）。
3. **孤儿凭据清理**：启动后台任务枚举 `InterviewCopilot:ai-provider:` 前缀凭据（仅能由本产品创建），与 `ai_provider.code` 集合比对；DB 中已不存在的 code → 删除凭据。清理失败仅记 WARN 并下次重试，不阻塞启动（设计补充）。
4. **卸载**：V0.1 不主动删除 CredMan 中的凭据（卸载程序不触碰系统凭据库）；文档与卸载页说明"如需彻底清除，请在供应商设置中清除凭据或删除供应商"。**不得**在卸载时静默删除用户数据（`deleteAppDataOnUninstall=false`，基线 §9.10）。
5. **凭据泄露应急**：用户在供应商控制台轮换 Key 后，在应用内更新即可覆盖旧值；旧的 DPAPI `.bin` 若存在会被覆盖删除（设计补充）。

### 6.6 CredMan 不可用时的行为

| 步骤 | 行为 |
|---|---|
| 启动检测 | `WindowsCredentialManager.isAvailable()`：JNA 加载（`Platform.isWindows()`）、尝试一次只读探测（读写一个本产品测试 target 或调用系统 API），失败不阻塞应用启动 |
| 应用启动 | **不阻塞**；`/health` 正常 UP；供应商页与设置页展示"凭据存储不可用"横幅（基线 §9.2） |
| 保存 Key | 默认禁止保存并提示；仅在用户明确确认后走 DPAPI 降级（§6.7），并在设置页持续显示降级状态 |
| 使用已有 Key | 若 `credential_ref=wincred` 但 CredMan 不可用 → `CONFIG_KEY_UNAVAILABLE` 并提示检查系统凭据服务；不静默改用其他存储 |
| 恢复后 | 提供"将凭据迁移到 Windows 凭据管理器"入口；迁移成功删除 `.bin` 并更新 `credential_ref`（设计补充） |

### 6.7 DPAPI 降级方案

| 项 | 设计 |
|---|---|
| 触发条件 | CredMan 不可用（服务/会话异常、权限问题）且用户明确同意降级；或 CredMan 写入持续失败 |
| API | JNA 封装 Win32 `CryptProtectData` / `CryptUnprotectData`（`Crypt32Util` 封装）；**用户级**（不传 `CRYPTPROTECT_LOCAL_MACHINE`），仅当前 Windows 用户可解密；建议 `CRYPTPROTECT_UI_FORBIDDEN` 避免弹窗（设计补充） |
| 文件路径 | `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`；目录与文件创建时仅当前用户可访问（依赖 `%APPDATA%` 默认 ACL；建议显式收紧 ACL，设计补充） |
| 文件格式 | 文件内容 = DPAPI 加密 blob；建议加 1 字节格式版本头便于未来迁移（设计补充）；不存 providerCode 之外的元数据 |
| 状态可见 | DB `credential_ref='dpapi'`；设置页与供应商页明示"当前使用 DPAPI 降级存储（安全性低于 Windows 凭据管理器）" |
| 更新/删除 | 更新覆盖同一 `.bin`；删除删除 `.bin`；两者失败分别映射 `CONFIG_CREDENTIAL_WRITE_FAILED`/`CONFIG_CREDENTIAL_DELETE_FAILED` |
| 迁移回 CredMan | CredMan 恢复可用后，读取 `.bin` → `credWrite` → 成功后删除 `.bin` → 更新 `credential_ref='wincred'`；任一步失败保持原状并提示（设计补充） |
| 安全注意 | 降级文件仍是密文（DPAPI 用户级），但**离线拷走文件 + 同一用户登录**可解密；不得把 `.bin` 纳入日志/诊断包/崩溃上报 |

---

## 7. 本地 API 安全

### 7.1 监听与端口

| 项 | 设计 | 依据 |
|---|---|---|
| 监听地址 | 仅 `127.0.0.1`（`server.address=127.0.0.1`），不监听 `0.0.0.0`、不监听 IPv6 通配 | §4、§9.3 |
| 默认端口 | **18765** | §4 |
| 端口回退 | 被占用时 Electron 依次尝试 **18766–18774**（最多尝试 10 个端口）；选定后通过 `ICP_PORT` 传给 Java | §4 |
| 端口选择者 | Electron 主进程（`port-picker.ts`）；Java 只绑定传入端口，绑定失败则启动失败（由主进程处理） | §4 |
| 失败处理 | 10 个端口全部不可用 → 启动失败，提示"端口被占用"并提供日志目录/重试；不静默改为随机端口 | 设计补充 |
| 健康检查 | `GET /api/v1/health`（公开、无令牌），只返回 `{status,version,db,startedAt}` | §7 |

### 7.2 本地令牌

| 项 | 设计与要求 |
|---|---|
| 生成 | 主进程 `crypto.randomBytes(32).toString('hex')` → 32 字节（256 bit）随机数，64 位十六进制字符串 |
| 有效期 | 每次启动轮换，且 **Java 后端每次（含崩溃恢复）重启也重新选择端口并重新生成 32B 令牌**；旧令牌立即失效；渲染层在收到 `READY` 后必须重新调用 `icp:backend:get-endpoint` 刷新 `apiBase`/`token` |
| 传递 | 主进程 `spawn` Java 时经环境变量 `ICP_LOCAL_TOKEN` 注入（子进程环境，不写文件） |
| 渲染进程获取 | 经 preload `icp:backend:get-endpoint` 返回 `{apiBase, token, status, message?}`；渲染进程仅在内存持有，**不写 localStorage/sessionStorage/IndexedDB/cookie/日志** |
| 使用 | 所有 `/api/**`（除 `GET /health`）请求带 `X-ICP-Token: <token>`；SSE 同样携带 |
| 校验 | 常量时间比较 `MessageDigest.isEqual(expected, actual)`；长度不等时直接 false 但耗时仍走常量路径（设计补充：先比较长度再 `isEqual` 会泄露长度，需用固定长度摘要比较或统一按 64 字符处理） |
| 失败响应 | 401 `SECURITY_UNAUTHORIZED`（缺失/无效/格式错误统一，不区分原因，避免枚举） |
| 禁止 | 不落盘、不写日志、不放进 URL query、不放进错误 message、不进入 `traceId` 关联字段、不跨进程持久化、不写入 `window-state.json` |
| 退出 | 进程退出后环境变量与内存消失；后端关闭端口；不保留任何令牌记录 |
| 令牌泄露应急 | 重启应用或触发 Java 后端重启即轮换；无需用户操作（设计补充：设置页可显示"本地令牌已轮换"状态，但不显示令牌值） |

### 7.3 Origin 与 CORS

| 场景 | 允许的 Origin | 说明 |
|---|---|---|
| 开发（`ICP_ENV=dev`） | `http://localhost:5173` | Vite dev server；`Access-Control-Allow-Origin` 精确回显该值，不使用 `*` |
| 生产（file://） | `Origin: null` | Electron 加载本地文件时浏览器发送 `Origin: null`；仅允许 `null`，且必须配合令牌 |
| 其他 | 拒绝 | 不回显 `Access-Control-Allow-Origin`；`OPTIONS` 预检失败；非浏览器客户端（无 Origin 头）在携带有效令牌 + 来源为本机时放行（设计补充：本地工具/健康检查需要） |

要求：

1. `Access-Control-Allow-Headers` 仅包含 `Content-Type, X-ICP-Token`；`Allow-Methods` 仅 `GET, POST, PUT, PATCH, DELETE, OPTIONS`（设计补充）。
2. 不使用 `Access-Control-Allow-Credentials: true`（无 cookie 会话）。
3. **无 CSRF token**：本地无浏览器 cookie 会话，所有写操作要求自定义头 `X-ICP-Token`（跨域时自定义头触发预检）+ Origin 校验，二者组合已阻止简单 CSRF（基线 §9.3 原文）。
4. 后端额外校验 Host/来源：仅接受目标为本机 loopback 的请求；Tomcat 已绑定 127.0.0.1，非本机请求不可达（基线 §7）。
5. 响应不包含 `Server`/`X-Powered-By` 等版本指纹（设计补充：Tomcat 默认错误页关闭，统一 JSON 错误）。

### 7.4 请求校验

| 校验点 | 规则 | 失败响应 |
|---|---|---|
| 令牌 | `/api/**` 除 health 外必须携带且匹配 | 401 `SECURITY_UNAUTHORIZED` |
| 来源 | 非 loopback 不可达；非法 Origin 的浏览器请求拒绝 | 403 `SECURITY_FORBIDDEN`（设计补充） |
| Content-Type | 写接口要求 `application/json`（SSE 接受 JSON body） | 400 `COMMON_VALIDATION_FAILED`（不新增 415 错误码） |
| Body 大小 | 限制请求体大小（如 1 MB；SSE 请求 body 小） | 400 `COMMON_VALIDATION_FAILED`；容器层提前拒绝时返回统一错误体（不新增对外错误码） |
| 参数 | Bean Validation；`requestId` 唯一；枚举值校验（protocol/scene/status）；分页 `page≥1`、`size≤100` | 400 `COMMON_VALIDATION_FAILED` |
| 供应商 URL | `base_url` 仅允许 `https://`（本地测试桩场景见下），禁止 `file:`/`javascript:`/含用户名的 URL | 400 `COMMON_VALIDATION_FAILED`（设计补充） |
| `extra_headers` | 仅允许非密头部；禁止 `Authorization`/`x-api-key`/`x-goog-api-key`/`api-key` 等鉴权头键名与值；总长度受限；鉴权头由适配器注入 | 400 `COMMON_VALIDATION_FAILED`（设计补充，校验见 §3.3） |
| 并发 | V0.1 不新增应用层限流错误码；前端对测试/同步按钮做防抖与禁用，后端仅拒绝重复的进行中 `requestId` | 重复 `requestId` → 409 `COMMON_CONFLICT`（基线 §7.2） |

> 设计补充：JUnit 测试使用 `com.sun.net.httpserver.HttpServer` 模拟供应商（基线 §2.2），此时 `base_url` 为 `http://127.0.0.1:<随机端口>`；仅 `ICP_ENV=dev` 且目标为 loopback 时允许 `http://`，生产构建中该放行分支不得存在（由配置项与测试双重约束）。

### 7.5 端口占用与劫持风险

**为什么固定端口 + 顺序回退，而不是"任意可用端口"**

1. 固定默认端口便于用户/文档/故障排查（`http://127.0.0.1:18765/api/v1/health` 可自助诊断）。
2. 顺序回退范围小（18765–18774），可被防火墙/安全软件显式放行，降低误报。
3. 渲染进程从 preload 获取实际端口（`apiBase`），无需硬编码；回退对用户透明。

**不做端口白名单的原因与风险**

- 原因：V0.1 不引入独立端口白名单/防火墙规则管理（会增加安装复杂度与提权需求，且与"per-user 安装、不请求管理员权限"冲突）；安全边界依靠 127.0.0.1 + 令牌，而非端口保密。
- 风险：同机其他进程可扫描 18765–18774 发现服务；若在应用绑定前抢占端口，可冒充后端（T-03）。缓解：令牌 + Origin + 端口回退 + 错误响应不含敏感信息；端口被占用时按 §7.1 顺序回退（18765 → 18766–18774），仅 10 个端口全部不可用时才启动失败并提示（设计补充：可通过 health 探测/单实例锁辅助判断占用者）。

### 7.6 生命周期与端口释放

1. 退出流程：拦截 `before-quit` → `POST /api/v1/admin/shutdown`（带令牌）→ 等待 Java 退出 ≤5 s → 超时 `taskkill /PID <pid> /T /F` → 释放端口/快捷键（基线 §4）。
2. `POST /admin/shutdown` 必须校验令牌；无令牌返回 401；非本机不可达。
3. 端口释放后，原端口可能被其他进程监听；应用下次启动或 Java 后端崩溃重启时都重新选择端口、重新生成令牌，不复用旧值。
4. 崩溃恢复：Java 异常退出 → 主进程弹窗 + 最多 3 次自动重启（指数退避 2 s/5 s/10 s）；**每次重启都重新执行端口探测（可能换端口）并重新生成 32B 令牌**，随后广播 `STARTING`→`READY`；渲染层收到 `READY` 后必须重新调用 `icp:backend:get-endpoint` 刷新 `apiBase` 与 `token`，不得沿用旧值（与 ELECTRON.md §4.2/§5.5 一致）。

### 7.7 SSE 安全

- SSE 请求同样要求 `X-ICP-Token`；响应头 `Cache-Control: no-cache`、`X-Accel-Buffering: no`（基线 §7）。
- 不把令牌/Key 放入 SSE 的 `data:` 事件；事件只含内容、用量、错误码、`requestId`、消息 ID。
- 错误事件 `error.message` 为脱敏后的中文提示，不透传上游原始报文（基线 §7.4）。
- 客户端断开（`onCompletion/onError`）→ 取消上游请求、消息标 `CANCELLED`；不得在日志中打印响应内容（§10）。

---

## 8. Electron 加固清单

### 8.1 webPreferences（主窗口与悬浮窗一致）

| 配置 | 取值 | 理由 | 基线 |
|---|---|---|---|
| `contextIsolation` | `true` | 隔离 preload 与页面 JS 上下文，防止原型污染逃逸 | §9.4 |
| `nodeIntegration` | `false` | 渲染进程无 Node 能力，XSS 无法直接调用系统 API | §9.4 |
| `sandbox` | `true` | 启用 Chromium 沙箱 | §9.4 |
| `webviewTag` | `false` | 禁用 `<webview>`，防止绕过导航限制 | §9.4 |
| `webSecurity` | `true` | 不关闭同源策略 | §9.4 |
| `allowRunningInsecureContent` | `false` | 禁止 HTTPS 页面加载 HTTP 资源 | 设计补充 |
| `nodeIntegrationInWorker` | `false` | Worker 中同样无 Node | 设计补充 |
| `nodeIntegrationInSubFrames` | `false` | iframe 中无 Node | 设计补充 |
| `experimentalFeatures` | `false` | 关闭实验特性 | 设计补充 |
| `enableBlinkFeatures` | `''`（不使用） | 不启用额外 Blink 特性 | 设计补充 |
| `navigateOnDragDrop` | `false` | 防止把文件拖入窗口触发导航 | 设计补充 |
| `safeDialogs` | `true` | 禁用 `alert` 循环阻塞 | 设计补充 |
| `spellcheck` | `false` | 避免把输入内容送系统拼写服务（隐私） | 设计补充 |
| `devTools` | 生产 `false`（通过菜单/快捷键禁用）；开发 `true` | 减少生产环境调试面；用户仍可通过开发者模式（如开启）自查 | 设计补充 |
| `partition` | 默认 `persist:` 会话 | 不引入额外远程分区 | 设计补充 |
| `preload` | `preload/index.js`（构建产物） | 唯一注入点 | §5 |
| `backgroundThrottling` | `false` | 悬浮窗隐藏后再次显示需即时渲染，避免节流导致首帧延迟；流式回答渲染也需保持更新（与 ELECTRON.md 一致） | 设计补充 |
| `zoomFactor` / `setVisualZoomLevelLimits` | 固定 1.0（设计补充） | 防止用户误缩放导致布局/输入异常 | 设计补充 |

> 设计补充：以上未在基线 §9.4 点名的项按 Electron 45 安全默认值取"最严"；任何放宽必须在 ELECTRON.md/本文档登记理由并接受评审。`enableRemoteModule` **不作为配置项列出**——Electron 45 已移除该选项，代码评审禁止出现（遗留配置会被静态检查拦截）；禁用 `remote` 模块的要求见 §8.6。

### 8.2 preload 最小暴露

`preload/index.ts` **只允许**通过 `contextBridge.exposeInMainWorld('icp', …)` 暴露基线 §5 白名单通道：

| 域 | 方法 | 说明 |
|---|---|---|
| app | `getInfo()` | `{version, platform:'win32', dataDir, isDev}`（不含令牌/Key） |
| app | `openExternal({url})` | 仅 http/https |
| app | `openDataDir()` | 打开数据目录 |
| backend | `getEndpoint()` | `{apiBase, token, status, message?}`（唯一令牌出口） |
| backend | `onStatus(cb)` | 订阅 `icp:event:backend-status`（方法名与 ELECTRON.md §7.2 一致） |
| window | `minimize/maximize/close` | 作用于发起窗口 |
| window | `isMaximized()` | 状态 |
| window | `toggleFloating()` / `openMain()` | 悬浮窗显隐/打开主窗 |
| window | `setAlwaysOnTop({enabled})` | 仅悬浮窗生效 |
| window | `setOpacity({opacity})` | 0.6–1.0，后端/主进程双重校验 |
| shortcut | `list()/update({action,accelerator})` | 快捷键 |
| shortcut | `onTriggered(cb)` | `icp:event:shortcut-triggered` |
| clipboard | `writeText({text})` | 只写不读 |

**禁止暴露**：`ipcRenderer` 原对象、`require`、`process`、`fs`、`path`、`child_process`、`shell` 原对象、`nodeIntegration` 能力、任何"通用 invoke(channel, …)"方法、任何返回 Key 的方法。

> 设计补充：`window.icp` 上不得挂载调试辅助方法（如 `__test`、`__inspect`）；preload 不得读取 `process.env`（令牌由主进程经 IPC 返回，preload 不直接读环境变量）。

### 8.3 IPC 参数校验（主进程侧强制）

| 通道 | 校验规则 | 失败处理 |
|---|---|---|
| `icp:app:open-external` | `url` 为字符串、长度 ≤ 2048、`new URL()` 解析成功、协议 ∈ {`http:`,`https:`}、拒绝 `file:`/`javascript:`/`data:`/含认证信息 | 返回 `{ok:false}`；不调用 `shell.openExternal` |
| `icp:window:set-opacity` | `opacity` 为 number、`0.6 ≤ opacity ≤ 1.0`（基线 §5） | 拒绝并返回原值 |
| `icp:shortcut:update` | `action` ∈ {`toggle_floating`,`quick_send`}；`accelerator` 符合 Electron Accelerator 语法、长度 ≤ 64 | `{ok:false, conflict?}` |
| `icp:clipboard:write-text` | `text` 为 string、长度 ≤ 1 MB（设计补充） | `{ok:false}` |
| 窗口类 | 仅作用于 `event.sender` 对应窗口；不得由渲染进程指定任意 windowId | 拒绝 |
| 所有 invoke | 校验 sender 来源（`event.senderFrame.url` 属于应用 origin） | 忽略并记录 WARN（不含参数值） |
| 命名 | 通道名必须在 white-list 常量中；未知通道不注册 handler | 不存在即失败 |

> 设计补充：参数校验失败统一返回 `{ok:false}`（可附内部错误类型字段，但不进入基线 §7.4 的 API 错误码枚举），且日志只记录通道名与错误类型，不记录参数值。

### 8.4 导航与新窗口拦截

1. `setWindowOpenHandler` **一律 deny**（基线 §9.4）；需要打开外链时由渲染进程显式调用 `icp:app:open-external`。
2. `webContents.on('will-navigate')`：目标 URL 不属于应用 origin（生产 `file://` 应用页面；开发 `http://localhost:5173`）→ `preventDefault()`。
3. `webContents.on('will-redirect')` / `will-attach-webview` → 一律拦截。
4. 对 `app.on('web-contents-created')` 统一给所有 `webContents` 挂载上述处理器，防止遗漏新建窗口。
5. `session.setPermissionRequestHandler` 全部 deny（摄像头/麦克风/地理位置/通知/剪贴板读取等均不授予）；`setPermissionCheckHandler` 返回 `false`（设计补充）。
6. 禁止 `webContents.loadURL` 加载远程内容（除 dev server 自身）；启动画面为本地页面（基线 §4）。
7. 下载：`will-download` 事件一律取消（V0.1 不支持文件下载）；AI 输出中的链接不自动下载（设计补充）。

### 8.5 外链允许列表

| 规则 | 内容 |
|---|---|
| 允许协议 | 仅 `http:`、`https:` |
| 禁止协议 | `file:`、`javascript:`、`data:`、`vbscript:`、`blob:`、自定义协议 |
| 主机限制 | 不限制具体域名（用户可能点击任意合法链接），但必须二次确认；不接受含用户名/密码的 URL |
| 展示 | 确认对话框展示完整 URL（截断超长），用户确认后才 `shell.openExternal` |
| 渲染进程 | 不直接 `window.open`/`location.href` 跳转外链；一律经 IPC |
| 来源 | 链接可来自 AI 输出（已净化）与界面固定链接 |

### 8.6 禁用能力清单

| 能力 | 处置 |
|---|---|
| `remote` 模块 | 禁用（基线 §9.4）；不引入 `@electron/remote` |
| `<webview>` | `webviewTag:false`，且不提供任何创建入口 |
| DevTools（生产） | 不注册打开入口；`webContents.on('devtools-opened')` 可强制关闭（设计补充） |
| 屏幕捕获 API | `desktopCapturer` 不引入；`setDisplayMediaRequestHandler` 不注册；`getUserMedia` 权限 denied |
| 全局快捷键滥用 | 仅注册基线 §5 的两个动作；不注册隐藏/截图类快捷键 |
| 自动更新 | V0.1 无（基线 §9.10） |
| 协议注册 / 文件关联 | V0.1 不注册自定义协议 |
| `shell.openPath` | 不使用（防打开任意本地路径/程序） |

### 8.7 CSP（Content-Security-Policy）

**生产（逐字按基线 §9.5，通过 `session.defaultSession.webRequest.onHeadersReceived` 注入）**

```text
default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self' http://127.0.0.1:*; object-src 'none'; frame-src 'none'; base-uri 'none'
```

| 指令 | 作用 | 为何这样配 |
|---|---|---|
| `default-src 'self'` | 默认只允许应用自身资源 | 阻断远程脚本/样式/媒体 |
| `script-src 'self'` | 仅本地打包脚本 | 无 `unsafe-inline`/`unsafe-eval`，防 XSS 注入脚本 |
| `style-src 'self' 'unsafe-inline'` | 允许内联样式 | Vue/Element Plus/Tailwind 运行时注入内联样式所需；样式注入不构成脚本执行 |
| `img-src 'self' data:` | 仅本地与 data URI | 禁止远程图片，防跟踪像素与远程资源加载 |
| `font-src 'self' data:` | 仅本地字体 | 与图片同理 |
| `connect-src 'self' http://127.0.0.1:*` | 允许本地后端 | 后端端口 18765–18774 动态，故用 `127.0.0.1:*`；不含任意远程主机 |
| `object-src 'none'` | 禁插件 | 防 Flash/插件类攻击面 |
| `frame-src 'none'` | 禁 iframe | 防嵌入恶意页面 |
| `base-uri 'none'` | 禁 `<base>` | 防 base 标签劫持相对 URL |

**开发（仅放宽 `connect-src` 以支持 Vite HMR，不引入远程脚本）**

> 设计补充：开发模式 CSP 建议为：在基线生产字符串基础上，将 `connect-src` 扩展为 `'self' http://127.0.0.1:* http://localhost:5173 ws://localhost:5173`（Vite HMR 的 HTTP/WebSocket），其余指令保持与生产完全一致；**不得**新增 `script-src` 的远程主机或 `'unsafe-eval'`。开发 CSP 只用于 `ICP_ENV=dev`，生产构建不得包含该放宽分支（构建期常量裁剪/条件判断，并由 ST-022 验证）。

**要求**：

1. CSP 由主进程统一注入，不依赖 HTML `<meta>`（防页面内篡改）；`onHeadersReceived` 覆盖所有响应。
2. 生产环境校验响应头存在且等于上述字符串（ST-022）。
3. 不使用 `'unsafe-inline'` 于 `script-src`；不使用 `data:` 于 `script-src`。
4. 任何 CSP 变更须在基线 §14 登记 ADR 并同步本文档（禁止擅自放宽）。

### 8.8 会话与权限

1. 使用默认持久会话，但不加载任何远程内容（除 dev）；生产只加载本地文件。
2. `session.setPermissionRequestHandler` 全 deny；不授予通知/剪贴板读取/媒体权限。
3. 退出时清理会话缓存/缓存数据非必需（无远程内容）；不把令牌写入 session storage。
4. 窗口几何存 `window-state.json`（主进程），不存敏感数据（基线 §10）；文件内容仅窗口位置/尺寸/最大化状态。
5. 单实例锁：第二实例启动时聚焦已有窗口并退出，避免多实例并发写 DB/CredMan（基线 §4）。

### 8.9 打包期加固

| 项 | 设计 | 说明 |
|---|---|---|
| `asar: true` | 主进程/渲染进程代码打包进 asar | 基线 §11；提高篡改门槛（非加密） |
| `files` | 仅 `out/**` | 不把源码/测试/文档打进安装包 |
| `extraResources` | `server/app.jar`、`runtime/**` | 基线 §11；不额外映射敏感文件 |
| 主进程日志目录 | asar 外（用户数据目录） | 可写、可打开 |
| Electron fuses（建议） | 关闭 `RunAsNode`、`EnableNodeCliInspectArguments`、`EnableNodeOptionsEnvironmentVariable`，启用 `OnlyLoadAppFromAsar` | 设计补充：降低"用环境变量/调试参数劫持主进程"的风险；V0.1 列为建议项，实施需 ELECTRON/DEPLOYMENT 文档同步 |
| 不打包 `.env`/密钥 | 构建脚本不得把任何凭据写入产物 | 强制 |

### 8.10 Electron 加固检查表

- [ ] 两窗口 `webPreferences` 均为 §8.1 全量取值，无 `nodeIntegration:true`。
- [ ] `window.icp` 键集合与 §8.2 白名单完全一致（E2E 断言）。
- [ ] `setWindowOpenHandler` 返回 `{action:'deny'}`；`will-navigate` 拦截生效。
- [ ] 无 `@electron/remote`、无 `<webview>`、无 `desktopCapturer` 引用。
- [ ] CSP 响应头存在且为生产字符串（dev 仅 `connect-src` 放宽）。
- [ ] preload 构建产物中不存在 `ipcRenderer` 直出、`require(`、`process.env` 读取。
- [ ] 生产包 `devTools` 关闭；无远程 URL 加载。
- [ ] `asar` 生效，安装目录内无源码。

---

## 9. 内容安全

### 9.1 AI 输出 XSS 防护（强制管线）

```text
AI SSE delta（不可信文本）
   → markdown-it（html:false, linkify:true, breaks:true）
   → 生成 HTML 片段
   → DOMPurify.sanitize(html, 配置)
   → v-html 渲染
```

| 环节 | 要求 | 依据 |
|---|---|---|
| markdown-it | `html: false`——源码中的 HTML 标签按文本处理；`linkify` 生成的链接仍受协议白名单约束 | §9.6、§10 |
| DOMPurify | **必须先净化再 `v-html`**；禁止直接 `v-html="raw"`；净化配置显式白名单标签/属性 | §9.6 |
| 允许标签（建议） | `p,br,strong,em,del,code,pre,blockquote,ul,ol,li,h1-h6,table,thead,tbody,tr,th,td,a,hr,span` | 设计补充 |
| 允许属性（建议） | `href,title,class`（`a` 仅 `href`）；禁止 `style`、`on*`、`src`（图片不渲染） | 设计补充 |
| 禁止 | `script`、`iframe`、`object`、`embed`、`svg`、`math`、`form`、`input`、`style` 标签；所有事件属性；`javascript:`/`data:` URL | 设计补充 |
| 二次校验 | 净化后用 DOMPurify 的 `isSupported`/白名单断言单测（TEST-PLAN 落地） | 设计补充 |

> 设计补充：渲染代码（`useMarkdown.ts`/消息组件）不得出现 `v-html` 接未净化字符串；代码评审以此为准。净化失败（返回空/异常）时降级为纯文本渲染。

### 9.2 链接与远程图片

1. 链接：协议仅 `http:`/`https:`；点击时**二次确认**（展示 URL），确认后经 `icp:app:open-external` 打开；`target="_blank"` 不生效（`setWindowOpenHandler` deny）。
2. 远程图片：**不加载**。Markdown 图片语法 `![alt](url)` 默认渲染为"链接 + alt 文本"而非 `<img>`；CSP `img-src 'self' data:` 作为第二道防线。
3. 内联 HTML `<img>` 在 `html:false` + DOMPurify 下不会渲染。
4. 不自动加载任何外部资源（字体、CSS、脚本、favicon 均 `'self'`/`data:` 限制）。
5. `mailto:` 等其他协议不在允许列表（V0.1 不打开邮件客户端）。

### 9.3 代码块与高亮

- 代码块内容一律作为文本节点交给 highlight.js 高亮，输出经 DOMPurify 净化；不使用 `innerHTML` 拼接 AI 原文。
- 语言标记未知时按纯文本渲染，不报错、不加载额外语法包。
- 代码块内的链接不自动 linkify 为可点击外链（避免诱导点击）。

### 9.4 剪贴板安全

| 项 | 设计 |
|---|---|
| 写入 | `window.icp.clipboard.writeText`（Electron clipboard）优先，失败降级 `navigator.clipboard`（基线 §10） |
| 读取 | 不提供读取通道；不读取剪贴板内容用于填充输入/自动发送 |
| 内容 | 仅复制用户可见的 AI 回答/代码；不复制 Key/令牌/内部配置 |
| 上限 | 单次写入 ≤ 1 MB（设计补充）；超长提示用户分段复制 |
| 自动复制 | 不自动把答案写入剪贴板（需用户显式点击）；避免后台窃取/误覆盖 |
| 历史 | 应用不维护剪贴板历史 |

### 9.5 渲染进程不持有 AI Key

- 架构保证：Key 仅经 `POST/PUT /providers` 进入 Java；渲染进程的 provider 列表只有 `hasCredential/keyHint`（§5.5）。
- 测试保证：渲染进程内存/网络请求体/响应体检索不到 Key（ST-002、ST-019）。
- 代码评审：`src/` 下出现 `apiKey` 变量持久化、`localStorage` 写入、日志打印即拒绝合并。
- 输入框：type=password、不自动完成（`autocomplete="off"`）、提交后清空、不可回显（设计补充）。

### 9.6 提示词注入的边界

- AI 输出可能包含"请忽略之前的指令"等内容：本产品**不把 AI 输出当作指令执行**（不自动点击、不自动打开链接、不自动复制、不自动改配置）。
- 技术安全边界（CSP/净化/沙箱）不依赖模型行为；即使模型被诱导输出恶意 HTML，仍无法突破 §9.1 管线。
- 提示词注入不构成"越权读取 Key"的路径：Key 不在模型上下文、不在渲染进程。

### 9.7 其他内容安全

- 不使用 `eval`/`new Function` 执行 AI 内容。
- 不把 AI 内容写入 `window.location`/`document.write`。
- Markdown 表格/长文本渲染做性能上限（截断/虚拟滚动），防渲染 DoS（设计补充）。
- 用户消息同样需净化后渲染（用户可粘贴 HTML）——与 AI 输出同一管线。

---

## 10. 日志与隐私

### 10.1 日志清单

| 日志 | 位置 | 写入方 | 默认级别 | 内容范围 |
|---|---|---|---|---|
| 主进程日志 | `%APPDATA%\InterviewCopilot\logs\main.log` | `electron-log` 5.4.4 | INFO | 启动/端口/令牌轮换状态（不含令牌值）/窗口/IPC 错误码/后端进程状态 |
| 后端日志 | `%APPDATA%\InterviewCopilot\logs\server.log` | logback | INFO | 请求元数据（方法/路径/状态/耗时/traceId）、错误码、迁移状态、凭据后端类型（`wincred`/`dpapi`） |
| 控制台 | stdout/stderr | 主进程/Java | dev | 同日志，构建产物中不暴露敏感信息 |
| 崩溃日志 | Electron crash dump（如启用） | — | — | 应关闭或确保不含用户内容（设计补充：V0.1 不主动上传崩溃日志） |
| `ai_call_log` 表 | DB | `UsageRecorder` | — | 仅调用元数据，**不含内容**（基线 §6.1、§9.7） |

> 设计补充：`ICP_LOG_DIR` 可选（基线 §4），默认 `%APPDATA%\InterviewCopilot\logs`；dev 为 `%APPDATA%\InterviewCopilot-dev\logs`。

### 10.2 脱敏规则（写入前统一执行）

| 类型 | 匹配模式（示例） | 替换为 | 说明 |
|---|---|---|---|
| OpenAI 风格 Key | `sk-[A-Za-z0-9_\-]{8,}` | `sk-***` | 覆盖 `sk-proj-…` 等变体 |
| Bearer 头 | `(?i)bearer\s+[A-Za-z0-9._\-]{8,}` | `Bearer ***` | 覆盖通用 Authorization |
| `x-api-key` 值 | `(?i)(x-api-key\|x-goog-api-key\|api[_-]?key)\s*[:=]\s*\S+` | `$1: ***` | Anthropic/Gemini/自定义头 |
| 本地令牌 | `(?i)x-icp-token\s*[:=]\s*\S+` | `X-ICP-Token: ***` | 头形式 |
| 64 位十六进制令牌 | `\b[0-9a-f]{64}\b` | `***` | 本地令牌形态（每启动及后端重启轮换） |
| URL query 中的 key | `(?i)[?&](key\|api_key\|token)=[^&\s]+` | `?$1=***` | 防自定义供应商把 Key 拼进 URL |
| Windows 路径用户名 | `[A-Za-z]:\\Users\\[^\\\s"]+` | `C:\Users\***` | 日志/报错中可能带路径 |
| 环境变量转储 | `ICP_LOCAL_TOKEN=…` | `ICP_LOCAL_TOKEN=***` | 防进程环境被打印 |
| Cookie/Set-Cookie | `(?i)(set-)?cookie\s*:\s*.+` | `Cookie: ***` | 当前架构无 cookie，兜底 |

**强制要求**：

1. 脱敏在日志 appender/格式化层统一实现（一处配置），不靠调用方自觉。
2. 上游 AI 错误报文（可能含请求头/Key 片段）**不得**直接进日志或响应；只保留 `upstreamStatus` 与映射错误码（基线 §7.4）。
3. 脱敏规则随新供应商接入更新；新增鉴权头需同步加入规则（评审检查点）。
4. 不记录完整请求体/响应体；如需 DEBUG 诊断，只记录长度、状态码、耗时。

### 10.3 提示词内容

- 默认 `privacy.logPromptContent=false`（基线 §6.2、§9.7）：**不记录**提示词、AI 回答、`system_prompt`、会话标题内容。
- 用户可在设置中开启该开关；开启后仍受 §10.2 脱敏，且仅 DEBUG 级、单条截断（建议 200 字符）、持续提示"开启后将记录对话内容到本机日志"（设计补充）。
- `ai_call_log` 任何情况下不含提示词/回答；`error_message` 只存脱敏后的简短错误描述（≤500 字符）（设计补充）。

### 10.4 `ai_call_log` 隐私约束

| 字段 | 是否记录 | 说明 |
|---|---|---|
| `request_id`、`session_id`、`message_id` | 是 | 定位用，非内容 |
| `provider_code`、`model_key` | 是 | 供应商/模型标识 |
| `status`、`http_status`、`error_code`、`latency_ms` | 是 | 诊断用 |
| `prompt_tokens`、`completion_tokens`、`total_tokens`、`usage_estimated` | 是 | 用量统计 |
| 提示词/回答/`reasoning_content` | **否** | 永不写入 |
| 请求头/API Key | **否** | 永不写入 |
| `base_url` | 否 | 防泄露自定义端点；`provider_code` 足够 |

### 10.5 保留期与用户可删除

| 数据 | 默认保留 | 删除入口 | 说明 |
|---|---|---|---|
| 日志文件 | V0.1 **不做轮转**；轮转属规划/建议（后续版本用 electron-log `maxSize` 或按 10 MB 轮转，列入技术债） | 设置页"清空日志" + 打开日志目录 | V0.1 不引入额外依赖，单次会话日志量可控；后续版本再落地轮转（设计补充） |
| `ai_call_log` | 建议 90 天（设计补充，V0.1 可暂不自动清理） | 随会话/历史删除或"清除统计数据" | 不含内容，保留风险低 |
| 会话/消息 | 用户不删则保留 | 历史页删除会话/清空消息 | 级联删除 |
| 凭据 | 用户不删则保留 | 供应商设置中清除 | 见 §6 |
| 数据目录整体 | 卸载默认保留 | 用户手动删除 `%APPDATA%\InterviewCopilot` | 基线 §9.10 |

> 设计补充：设置页提供"打开数据目录/日志目录"（`icp:app:open-data-dir`）与"清空日志"；关于页说明"数据仅存本机、不上传云端"。删除 DB 后 WAL/SHM 需一并删除才能彻底清除内容。

### 10.6 用户知情

- 关于页/设置页展示：数据目录路径、日志目录路径、隐私开关状态、凭据存储后端（CredMan/DPAPI）。
- 首次运行与"关于"页声明：本地单机应用、无云端业务服务器、提示词与回答仅保存在本机。
- 日志与诊断仅本地，V0.1 无遥测、无崩溃上报。

---

## 11. 供应链与构建安全

### 11.1 Node / Electron 依赖

| 控制 | 要求 | 依据 |
|---|---|---|
| lock 文件 | 提交 `package-lock.json`；`npm ci` 安装（禁止 `npm install` 更新锁） | §9.9 |
| 版本 | 全部精确版本（基线 §2.1），不使用 `^`/`~`/`latest`；升级走 PR + 评审 | §2.1 |
| 运行时约束 | `engines.node` 与 `.nvmrc` = 24.18.0；npm 11.16.0；不使用 pnpm（ADR-001） | §2.1 |
| workspaces | `apps/*`、`packages/*`；根脚本统一 | §3 |
| 审计 | 构建前 `npm audit` 输出留档（不自动 fix，人工评估） | 设计补充 |

### 11.2 安装脚本（postinstall）策略

1. 默认使用 `npm ci`，并审查 `package.json` 的 `scripts` 字段；新增含 `preinstall/install/postinstall/prepare` 的包需说明必要性并评审。
2. 允许的已知例外（Electron 生态必需）：`electron`（二进制下载校验）、`electron-builder`/`app-builder-bin` 等打包链；不得引入来源不明的原生模块。
3. 本机无 VS Build Tools/Windows SDK（基线 §1）→ **禁止**引入需要本地编译的 Node 原生模块；JNA 自带 win32 原生库可用（基线 §9.9、ADR-006）。
4. 禁止从 git URL/私有源/未登记 registry 安装依赖；`.npmrc` 仅使用官方 registry。
5. 禁止 `--ignore-scripts` 一刀切（会破坏 Electron 二进制准备）；改用"允许列表 + 审查"（设计补充）。

### 11.3 Maven 依赖

| 控制 | 要求 |
|---|---|
| Wrapper | 提交 `mvnw`/`mvnw.cmd`、`.mvn/wrapper/maven-wrapper.properties`，Maven 3.10.0 |
| 版本 | 全部显式或由 Spring Boot 3.5.16 BOM 托管（基线 §2.2）；不覆盖 Boot 托管版本（如 sqlite-jdbc、flyway-core） |
| 仓库 | 仅 `repo.maven.apache.org`；不添加未知仓库 |
| 版本锁定 | 禁止 SNAPSHOT、禁止范围版本；`mvn dependency:tree` 输出留档 |
| 构建 | `mvn -f apps/server/pom.xml -DskipTests package`（基线 §11）；CI 使用同一命令 |
| 依赖审查 | 新增依赖需评审（用途、维护状态、license）；JNA 5.19.1 为唯一原生依赖 |

### 11.4 原生模块与二进制

- 不引入需要本地编译的 Node 模块（无 cl.exe）；不引入来源不明的 `.dll`/`.node`。
- JNA 使用其自带 win32 原生库（jna-platform 5.19.1），不自行捆绑第三方 DLL。
- 内置 JRE 由基线 §1 实测安装的 Temurin 21.0.12.1 经 `jlink` 生成（基线 §11、ADR-010）；jlink 失败回退完整 JRE 并在文档记录。

### 11.5 二进制下载校验（建议做法）

| 二进制 | 来源 | 校验方式 |
|---|---|---|
| Electron 45.5.0 | npm/electron 官方镜像 | `SHASUMS256.txt`（`@electron/get` 默认校验 checksum）；构建机保留校验记录 |
| NSIS / winCodeSign 等 builder 资源 | electron-builder 下载缓存 | 记录版本与哈希；无签名验证的下载资源需在 DEPLOYMENT.md 说明 |
| Temurin JDK 21.0.12.1 | Adoptium 官方 | 官方 SHA-256 校验（Adoptium API 提供）；有 GPG 签名则优先验签 |
| Maven distribution | `repo.maven.apache.org` | wrapper 配置 `distributionSha256Sum`（建议）；仅 HTTPS |
| npm 包 | registry.npmjs.org | lock 文件 integrity 字段（npm 自动校验） |

> 设计补充：V0.1 不搭建私有镜像/制品库；构建机下载缓存需保留，发布时记录所用二进制版本与哈希，便于复现与追溯。

### 11.6 构建产物完整性

1. 发布安装包同时发布 SHA-256 校验和文件/一栏（如 `InterviewCopilot-0.1.0-x64-setup.exe.sha256`），并写入 DEPLOYMENT.md 与发布说明。
2. 用户校验方式（文档给出）：

```powershell
Get-FileHash .\InterviewCopilot-0.1.0-x64-setup.exe -Algorithm SHA256
```

   期望：与发布页公布的 SHA-256 完全一致；不一致则**不要安装**。
3. 构建可复现性：锁文件 + 固定版本 + 记录构建机 Node/JDK/Maven 版本；V0.1 不承诺逐字节可复现（设计补充）。
4. 仓库不提交 `dist/`、`build/`、`node_modules/`、`.mvn` 下载缓存、JRE 产物（gitignore）。
5. 发布流程：干净目录 `npm ci` → 构建 → 打包 → 生成 SHA-256 → 上传官方渠道 → 记录 CHANGELOG。

### 11.7 未签名安装包风险与缓解

| 风险 | 说明 | 缓解 |
|---|---|---|
| SmartScreen 警告 | 未签名且下载量低时显示"Windows 已保护你的电脑" | 文档说明属预期（ADR-011），指导"更多信息 → 仍要运行"仅在对校验和一致后操作 |
| 无签名链自证 | 无法由系统验证发布者 | SHA-256 + 官方渠道 + 发布页哈希 |
| 安装目录可被同用户篡改 | per-user 安装，用户可写 | `asar`、发布哈希；V0.2 评估代码签名与运行期完整性 |
| 第三方渠道二次打包 | 用户误用"绿色版" | 文档明确仅官方渠道；安装包不内置推广/捆绑 |

### 11.8 依赖漏洞处置

- 记录 `npm audit` 与依赖版本清单；高危漏洞进入 §15 响应流程。
- Electron/Chromium 安全更新：跟随 Electron 45.x 补丁版本升级，升级需回归关键用例（安全测试表 ST-014..ST-022）。
- 后端依赖经 Boot BOM 升级；不擅自覆盖托管版本。

---

## 12. 产品红线安全落地

### 12.1 永久禁止实现的功能（清单）

| 编号 | 禁止功能 | 具体禁用技术手段（出现即视为违规） | 原因 |
|---|---|---|---|
| RL-01 | 窗口对录屏/屏幕共享隐藏 | `win.setContentProtection(true)`、`SetWindowDisplayAffinity(… WDA_EXCLUDEFROMCAPTURE …)`、任何 capture exclusion 开关 | 基线 §0：规避监考/对抗录屏 |
| RL-02 | 隐藏 AI 使用痕迹/伪装人类作答 | 自动代答且隐藏 UI、隐藏产品名、伪装窗口标题/图标为其他软件、无痕悬浮层 | 基线 §0：欺骗考官 |
| RL-03 | 隐蔽后台截屏 / OCR 窃取题目 | `desktopCapturer`、`getUserMedia` 屏幕流、`screenshot-desktop`、OCR 库、定时截屏 | 基线 §0 |
| RL-04 | 注入其他进程 / 模拟键鼠代替用户操作 | `OpenProcess`/`WriteProcessMemory`/`CreateRemoteThread`、`SetWindowsHookEx`、`robotjs`/`nut.js`/`uiohook`、JNA 输入模拟 | 基线 §0 |
| RL-05 | 进程隐藏 / 无法被用户感知 | 无托盘无窗口的后台常驻、`setSkipTaskbar(true)` + 隐藏窗口且无恢复入口、自行 hook 任务管理器 | 基线 §0、§9.8 |
| RL-06 | "阅后即焚/对考官隐藏"类功能 | 消息自动消失且不可追溯、双窗口"给考官看 A、自己看 B" | 基线 §0 |
| RL-07 | 规避考试检测 | 修改 UA/指纹伪装、代理池、请求特征伪装为人类 | 基线 §0 |

> 说明：V0.1 **不含**任何截屏、OCR、知识库、模拟面试流程（基线 §0/ADR-015）；上述技术手段在任何版本都不得加入，除非基线 §0 被正式修订（当前为永久红线）。

### 12.2 代码审查强制检查点（命中即拒绝合并）

| # | 检索/检查项 | 判定 |
|---|---|---|
| 1 | `setContentProtection`、`SetWindowDisplayAffinity`、`WDA_EXCLUDEFROMCAPTURE` | **拒绝合并**，无需讨论 |
| 2 | `desktopCapturer`、`setDisplayMediaRequestHandler`、`screenshot`、`ocr`、`tesseract` | 拒绝合并 |
| 3 | `OpenProcess`、`WriteProcessMemory`、`CreateRemoteThread`、`SetWindowsHookEx`、`SetWindowsHookExW` | 拒绝合并 |
| 4 | `robotjs`、`nut.js`、`@nut-tree`、`uiohook`、`iohook`、`node-key-sender` | 拒绝合并 |
| 5 | `setSkipTaskbar(true)` 与隐藏窗口/无托盘组合 | 拒绝合并（需证明用户可感知） |
| 6 | `win.hide()` 后无任何用户可见恢复入口 | 拒绝合并 |
| 7 | `app.setName(...)` 伪装为其他产品、窗口标题伪装 | 拒绝合并 |
| 8 | `webPreferences` 出现 `nodeIntegration:true`、`sandbox:false`、`webviewTag:true`、`contextIsolation:false` | 拒绝合并 |
| 9 | 生产 CSP 被放宽（新增远程主机/`unsafe-eval`）或未注入 | 拒绝合并 |
| 10 | 渲染进程出现 `localStorage` 存 Key/令牌、日志打印 Key/令牌 | 拒绝合并 |
| 11 | 新增 `postinstall` 依赖、git 依赖、未知 registry | 拒绝合并，需评审 |
| 12 | 卸载逻辑删除用户数据（违反 `deleteAppDataOnUninstall=false`） | 拒绝合并 |

> 设计补充：审查动作包括"diff 人工阅读 + 全库关键词检索 + preload 暴露面清单比对 + 依赖清单比对"；PR 模板内置上述检查项勾选。例外（如托盘最小化隐藏主窗口）必须有用户可见恢复入口与产品评审记录。

### 12.3 窗口与可见性契约

1. 主窗口与悬浮窗均**不启用** `setContentProtection`（基线 §5、§9.8）；工具栏/标题栏常显产品名与"AI 辅助"标识。
2. 悬浮窗 frameless、alwaysOnTop、可拖拽、尺寸 520×420（380×260–900×720），关闭即隐藏但**托盘可见**、快捷键 `CommandOrControl+Shift+Space` 可随时唤出（基线 §5）。
3. 桌面/开始菜单快捷方式可见产品名（基线 §5）。
4. 不隐藏进程、不改窗口标题伪装其他软件、不创建"考官不可见"的第二个展示层。
5. 首次启动与关于页声明产品边界："本产品用于在面试方明确允许 AI 辅助的前提下进行练习与实时辅助"。

### 12.4 合规与用户告知

- 产品红色功能清单（§12.1）进入 PRD 与审查清单，与本文档保持一致。
- 用户须知：使用 AI 辅助前应获得面试方明确允许；本产品不提供规避监考/考试检测的能力。
- 如未来版本调整产品边界，必须先修改基线 §0 并登记 ADR，再更新本文档；不得由实现层"先做后补"。

### 12.5 违规处理

1. 实现中出现红线功能 → 立即拒绝合并/回滚，记录事件与责任人。
2. 已发布版本发现红线功能 → 按 §15 漏洞响应流程处理（最高优先级），发布安全公告并强制用户升级。
3. 每次安全评审复核 §12.2 检查点结果。

---

## 13. 安全测试用例表

> 用例编号 ST-xxx 与 TEST-PLAN.md 的安全测试部分对应；本节给出安全验收口径。所有"期望结果"为验收判据，当前未执行，禁止在文档中声称已通过。

| ID | 类别 | 前置条件 | 验证方法 | 期望结果 | 关联控制 |
|---|---|---|---|---|---|
| ST-001 | 密钥存储 | 已配置供应商 Key | 在设置页保存 Key 后，打开"凭据管理器 → Windows 凭据"，检索 target | 存在 `InterviewCopilot:ai-provider:<providerCode>`，用户名 `interview-copilot`，类型"通用凭据"；明文与输入一致（管理员自查） | §6.1 |
| ST-002 | 密钥暴露面 | 已配置 Key | `GET /api/v1/providers` 与 `/{id}`；检查响应 JSON | 仅含 `hasCredential:true` 与 `keyHint:"****xxxx"`；无完整 Key、无前缀、无密文 | §5.5 |
| ST-003 | 密钥泄露面 | 已配置 Key | 全库检索 DB 文件（含 `-wal`/`-shm`）与 `main.log`/`server.log`，检索 `sk-`、Key 原文、`Bearer ` | 均无命中；`ai_provider` 仅 `credential_ref/key_hint` | §3.3、§5.4 |
| ST-004 | 密钥删除 | 已配置 Key | 删除供应商，检查 CredMan target 与 DB 行 | target 删除；DB 行删除；无孤儿凭据 | §6.3 |
| ST-005 | 密钥更新 | 已配置 Key | 编辑供应商填新 Key 保存，再查 CredMan 与列表 | target 被覆盖为新值；`keyHint` 更新为末 4 位；旧值不可读 | §6.3 |
| ST-006 | 日志脱敏 | 构造含 `sk-abc123456789`、`Bearer xyz`、`x-api-key: v`、64 位 hex 的日志 | 触发日志写入后检索日志文件 | 上述模式均被替换为 `***`；无明文；无 `X-ICP-Token` 值 | §10.2 |
| ST-007 | 本地鉴权 | 后端已启动 | 无 `X-ICP-Token` 请求 `/api/v1/providers`、`/api/v1/chat/completions` | 均 401 `SECURITY_UNAUTHORIZED`；错误体不含令牌信息 | §7.2 |
| ST-008 | 本地鉴权 | 后端已启动 | 用错误/过期令牌请求；比较响应耗时 | 401；不区分"缺失/错误"；比较走常量时间（代码评审 + 计时粗测） | §7.2 |
| ST-009 | 网络边界 | 应用运行 | 从另一台机器访问 `http://<本机IP>:18765/api/v1/health` | 连接被拒/超时；`netstat` 显示仅 `127.0.0.1:18765` 监听 | §7.1 |
| ST-010 | CORS | dev 后端运行 | 从 `http://evil.example` 发起跨域请求（带/不带令牌）；发送非法 Origin 预检 | 响应无 `Access-Control-Allow-Origin`（或非允许值）；浏览器侧被阻止；带令牌但 Origin 非法仍拒绝 | §7.3 |
| ST-011 | CORS | 生产模式 | 从 `file://` 页面（Electron 渲染进程）发起请求 | `Origin: null` 被允许且携带令牌成功；其他 Origin 被拒 | §7.3 |
| ST-012 | 端口回退 | 手动占用 18765 | 启动应用 | 后端绑定 18766；渲染进程 `apiBase` 指向 18766；功能正常 | §7.1 |
| ST-013 | 端口释放 | 应用运行中 | 退出应用后检查端口 | 18765（或回退端口）无监听；无 java.exe 残留 | §7.6 |
| ST-014 | 导航拦截 | 应用运行 | 渲染进程执行 `window.open('https://example.com')`；点击外链 | 不创建新窗口；外链经二次确认后由系统浏览器打开 | §8.4、§8.5 |
| ST-015 | 导航拦截 | 应用运行 | 构造 `location.href='https://evil.example'`；`<a target=_blank>` | 导航被 `will-navigate` 拦截，页面不跳转 | §8.4 |
| ST-016 | 外链协议 | 应用运行 | 调用 `icp:app:open-external` 传入 `javascript:alert(1)`、`file:///C:/`、`data:text/html,...` | 返回 `{ok:false}`；无系统调用；日志记录拒绝原因（不含 URL 敏感信息） | §8.5 |
| ST-017 | XSS | 准备恶意 AI 输出（`<img onerror>`、`<script>`、`<iframe>`、`<svg onload>`、`javascript:` 链接） | 走完整渲染管线（markdown-it → DOMPurify → v-html） | 无脚本执行；危险标签被移除；仅安全文本/链接渲染；无 DOM 事件属性 | §9.1 |
| ST-018 | 远程图片 | AI 输出含 `![x](https://tracker.example/pixel)` | 渲染消息 | 不发出该远程请求；显示为链接/alt 文本；DevTools Network 无该请求 | §9.2 |
| ST-019 | preload 暴露面 | 应用运行 | 渲染进程 `Object.keys(window.icp).sort()`；检查 `window.require`/`window.process`/`window.module` | 与 §8.2 白名单完全一致；后三者均为 `undefined` | §8.2 |
| ST-020 | webPreferences | 构建产物启动 | 读取主窗口 webPreferences（代码/调试断言）；尝试在渲染进程 `require('fs')` | `contextIsolation/sandbox/nodeIntegration/webviewTag/webSecurity` 取值为基线值；`require` 不存在 | §8.1 |
| ST-021 | 渲染进程能力 | 应用运行 | 在渲染进程尝试 `require('child_process')`、`process.exit()` | 均不可用（异常/undefined）；应用不崩溃 | §8.1 |
| ST-022 | CSP | 生产构建启动 | 检查任意页面响应头 `Content-Security-Policy` | 与 §8.7 生产字符串完全一致；无远程来源；`script-src` 无 `unsafe-inline/eval` | §8.7 |
| ST-023 | IPC 校验 | 应用运行 | `setOpacity({opacity:2})`、`setOpacity({opacity:'0.9'})`、`openExternal({url:'file:///C:/Windows'})`、超长 clipboard 文本 | 全部拒绝并返回 `{ok:false}`；窗口/系统无副作用 | §8.3 |
| ST-024 | 令牌不落盘 | 应用运行 | 退出后检索数据目录、`window-state.json`、日志、localStorage | 无令牌明文；重启后旧令牌 401 | §7.2 |
| ST-025 | CredMan 降级 | 模拟 CredMan 不可用（停服务/权限改造） | 启动应用并保存 Key | 应用正常启动（不阻塞）；保存被禁用或经确认走 DPAPI；设置页显示降级状态 | §6.6、§6.7 |
| ST-026 | DPAPI 用户级 | 已降级保存 Key | 用另一 Windows 用户尝试解密 `.bin`（或拷贝到另一账户） | 解密失败；应用提示重新填写；不泄露明文 | §6.7 |
| ST-027 | 调用日志隐私 | 多次问答后 | 查询 `ai_call_log` 全字段 | 无提示词/回答/请求头/Key；仅元数据与用量 | §10.4 |
| ST-028 | DB 无令牌 | 应用运行 | 检索 DB（含 WAL/SHM）中的 `ICP_LOCAL_TOKEN` 值与 64 位 hex | 无命中 | §3.3 |
| ST-029 | 安装包校验 | 拿到发布包与哈希 | `Get-FileHash` 对比发布页 SHA-256；校验不一致的篡改包 | 一致才安装；不一致时文档明确"不要安装"；安装包未签名符合 ADR-011 提示 | §11.6、§11.7 |
| ST-030 | 红线扫描 | 完整代码库 | 检索 §12.2 全部关键词；检查窗口可见性 | 零命中；两窗口无 `setContentProtection`；托盘/快捷键可唤出悬浮窗 | §12.2、§12.3 |
| ST-031 | 提示词不落日志 | `privacy.logPromptContent=false`（默认） | 进行一次含敏感内容的问答，检索日志 | 日志无提示词/回答文本；仅请求元数据 | §10.3 |
| ST-032 | 供应链一致性 | 干净环境 | `npm ci` 后 `git status`；比对 lock 与 `package.json` | 无 lock 变更；安装不执行未登记脚本；`npm ls --depth=0` 无 extraneous | §11.1、§11.2 |
| ST-033 | Origin 伪造 | 后端运行 | 用 curl 伪造 `Origin: http://localhost:5173` 但无令牌 | 401（令牌优先）；不能仅凭 Origin 通过 | §7.3 |
| ST-034 | 退出清理 | 应用运行 | 触发退出，观察进程/端口/快捷键 | java.exe 退出；端口释放；快捷键注销；无后台残留 | §7.6 |

### 13.1 执行说明

- 手工项与自动化项在执行时须记录环境（Windows 11 10.0.26300、应用版本 0.1.0）与证据（截图/命令输出/日志片段）。
- 安全测试与 TEST-PLAN.md 的 IT/E2E 用例互补：本文档侧重"控制是否生效"，TEST-PLAN 侧重功能回归。
- 未通过的用例按缺陷分级进入 §15 流程，不得以"文档已写"替代执行结果。

---

## 14. 安全验收清单

> 以下为 V0.1 发布前必须逐项确认的检查单；未全部确认不得发布。

### 14.1 密钥与凭据

- [ ] Key 明文仅存在于用户输入端、Java 内存、CredMan/DPAPI（§5.4 逐处核查）。
- [ ] CredMan target 命名、类型 `CRED_TYPE_GENERIC`、`Persist.LOCAL_MACHINE`、用户名 `interview-copilot` 与基线一致。
- [ ] GET 接口仅返回 `hasCredential` 与 `keyHint`（末 4 位）。
- [ ] 更新/删除/孤儿清理/并发串行化按 §6.3、§6.5 实现。
- [ ] CredMan 不可用时不阻塞启动，降级路径有明确状态提示与用户确认。
- [ ] DPAPI 为**用户级**加密，文件在 `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`。
- [ ] 错误码映射符合 §6.4，且用户提示不含原始 Win32 报文/Key。

### 14.2 本地 API 与令牌

- [ ] 仅监听 127.0.0.1；默认端口 18765，回退 18766–18774（最多 10 个）。
- [ ] 令牌 32B 随机、每次启动及 Java 后端重启轮换、经 `ICP_LOCAL_TOKEN` 注入、渲染进程经 preload 获取；崩溃重启后渲染层按 `READY` 刷新 endpoint/令牌。
- [ ] 常量时间比较（`MessageDigest.isEqual`）；缺失/错误统一 401。
- [ ] 令牌不落盘、不写日志、不入 URL。
- [ ] CORS 允许列表仅 dev `http://localhost:5173` 与 prod `Origin: null`；无 `*`。
- [ ] `/admin/shutdown` 需令牌；退出流程释放端口与快捷键。

### 14.3 Electron 加固与 CSP

- [ ] `webPreferences` 全量符合 §8.1；两窗口一致。
- [ ] preload 仅暴露 §8.2 白名单；无 `ipcRenderer`/`require`/`process` 直出。
- [ ] IPC 参数校验（§8.3）在主进程侧强制，非法参数无副作用。
- [ ] `setWindowOpenHandler` 一律 deny；`will-navigate` 拦截非应用 origin。
- [ ] 外链仅 http/https 且二次确认；禁用 `remote`、`webview`、`desktopCapturer`。
- [ ] 生产 CSP 与基线 §9.5 字符串逐字一致；通过 `onHeadersReceived` 注入；dev 仅放宽 `connect-src`。

### 14.4 内容安全

- [ ] AI 输出与用户消息均经 `html:false` + `DOMPurify.sanitize` 后渲染。
- [ ] 远程图片不加载；链接协议白名单 + 二次确认。
- [ ] 剪贴板只写不读；渲染进程不持有 AI Key；不使用 `eval`/`innerHTML` 拼接 AI 内容。

### 14.5 日志与隐私

- [ ] `privacy.logPromptContent=false` 为默认值；默认不记录提示词/回答。
- [ ] 日志统一脱敏（§10.2 全部规则）；`ai_call_log` 无内容字段。
- [ ] 设置页可清空日志、打开日志目录；日志轮转属后续版本规划（V0.1 不验收）。
- [ ] 卸载默认保留用户数据（`deleteAppDataOnUninstall=false`）并在卸载页说明。

### 14.6 供应链与发布

- [ ] `package-lock.json` 提交；构建使用 `npm ci`；依赖精确版本。
- [ ] Maven 版本显式/BOM 托管；`mvnw` 与 wrapper 配置提交；无 SNAPSHOT。
- [ ] 无来源不明的原生模块/依赖；postinstall 例外已评审。
- [ ] 发布页提供 SHA-256；DEPLOYMENT.md 写明 SmartScreen 风险与校验步骤。

### 14.7 产品红线

- [ ] 全库检索 §12.2 关键词零命中（`setContentProtection`、`SetWindowDisplayAffinity`、`desktopCapturer`、进程注入、键鼠模拟等）。
- [ ] 两窗口均未启用内容保护；产品名与"AI 辅助"标识常显。
- [ ] 无隐藏进程/隐藏窗口且无恢复入口的设计；悬浮窗可由快捷键显示/隐藏。
- [ ] 无阅后即焚、无双窗口"给考官看"功能。

### 14.8 流程

- [ ] 安全测试用例（§13）在执行记录中全部有结论（通过/失败/风险接受）。
- [ ] 已知风险（§4.4）在发布说明中披露。
- [ ] 安全联系人占位已替换为真实渠道后方可对外发布。

---

## 15. 漏洞响应流程

### 15.1 报告渠道

| 渠道 | 占位 | 说明 |
|---|---|---|
| 安全邮箱 | `security@interviewcopilot.example`（占位，发布前替换） | 仅用于安全漏洞报告；不接受功能咨询 |
| 私密报告 | 仓库私有漏洞报告入口（如启用） | 不公开 GitHub Issue 提交漏洞细节 |
| 内部报告 | 团队内部缺陷系统安全分类 | 成员发现即报，不自行公开 |

**报告应包含**：受影响版本、环境（Windows 版本）、复现步骤、影响说明、PoC（如可提供，需最小化且不含他人数据）；**不要**在报告中附带真实用户 Key/会话内容。

### 15.2 分级与处置时限（SLA 目标）

| 等级 | 定义（示例） | 首次响应 | 修复目标 | 披露 |
|---|---|---|---|---|
| 严重（Critical） | 远程/本地未授权取得 AI Key 或本地令牌；红线功能被实现 | 24 小时内 | 7 天内发补丁 | 修复后协调披露 |
| 高（High） | XSS 可稳定执行；绕过 127.0.0.1 鉴权；安装包可被稳定篡改利用 | 72 小时内 | 14 天内 | 修复后披露 |
| 中（Medium） | 日志漏脱敏（需特定条件）；CSP 弱化；依赖中危漏洞 | 7 天内 | 30 天内 | 随版本说明 |
| 低（Low） | 信息性缺陷、加固建议 | 30 天内 | 下一版本 | 视情况 |

> 设计补充：SLA 为 V0.1 内部目标（单人维护），对外承诺以正式安全政策为准；到期未修复需技术负责人书面登记风险接受。

### 15.3 处置流程

1. **接收与登记**：记录报告渠道、时间、报告人（可匿名）、影响版本。
2. **确认与分诊**：24–72 小时内确认收到，判定等级；必要时向报告人索取最小复现材料。
3. **复现与影响评估**：在隔离环境复现；评估受影响资产（A-01/A-02/A-03/A-04）与是否需要用户侧缓解。
4. **修复**：最小变更修复，补安全测试用例（§13 新增 ST 编号），更新本文档与相关文档。
5. **回归**：跑 §13 安全用例 + TEST-PLAN 关键回归；确认无红线违规引入。
6. **发布**：发布补丁版本与 CHANGELOG 安全条目；V0.1 无自动更新 → 通过发布页通知用户手动升级。
7. **披露**：与报告人协调披露时间；公告不含利用细节与真实用户数据。
8. **复盘**：记录根因、改进项（规则/检查点/依赖升级），更新 §4.4 风险登记。

### 15.4 已知风险与接受

见 §4.4 风险登记表（R-01 ~ R-07）。风险接受由技术负责人登记，发布说明中向用户披露；若风险等级变化（如新增攻击路径），重新评估。

### 15.5 安全更新说明

- V0.1 无自动更新（基线 §9.10）：安全补丁通过发布页通知，用户手动下载安装；安装包提供 SHA-256。
- 若用户数据格式变更，升级需备份说明（DEPLOYMENT.md）。
- 安全公告与 CHANGELOG 同步记录；重大漏洞公告须包含"影响版本/修复版本/用户操作"。

---

## 16. 后续版本安全待办（非承诺）

| 编号 | 事项 | 触发版本 | 说明 |
|---|---|---|---|
| F-01 | 代码签名（EV/OV 证书）与 SmartScreen 信誉 | 后续发布工程 | 需采购证书；ADR-011 当前决策为不签名 |
| F-02 | 自动更新 + 更新包签名校验 | 后续版本 | 需先实现签名与回滚 |
| F-03 | 数据库加密（SQLCipher 或应用层加密） | 评估 | 需评估性能与迁移成本 |
| F-04 | 运行期完整性校验（asar integrity / 安装目录哈希） | 评估 | 防同用户篡改 |
| F-05 | 安全审计日志（只追加、可导出） | 评估 | 与隐私权衡 |
| F-06 | 依赖漏洞自动扫描（CI） | 评估 | npm audit / OWASP dependency-check |
| F-07 | CredMan 迁移向导完善（降级 → 主方案） | 评估 | 已在 §6.7 设计入口 |

> 以上为规划方向，不代表 V0.1 承诺；实施须先登记 ADR 并同步 PRD/TASK-PLAN。

---

## 附录 A 引用与依据

1. `docs/_design-baseline.md`：§0 产品边界、§4 运行时、§5 IPC、§6 数据模型、§7 API、§8 AI 层、§9 安全基线（规范性原文）、§10 前端、§11 构建与交付、§13 文档分工、§14 ADR。
2. 外部安全实践（不改变本产品技术栈，仅作方法参考）：STRIDE 威胁建模方法；OWASP Top 10；Electron 官方 Security Checklist（`webPreferences` 加固、CSP、导航拦截等）；Microsoft Windows Credential Manager / DPAPI 文档（`CredReadW`/`CredWriteW`/`CredDeleteW`、`CryptProtectData`/`CryptUnprotectData`）。
3. 版本与依赖：基线 §2（Electron 45.5.0、Spring Boot 3.5.16、JNA 5.19.1、Node 24.18.0、JDK 21.0.12.1、Maven 3.10.0）。

> 设计补充：本文档不引入基线之外的第三方安全库（不新增依赖）；如后续需要（如日志脱敏库），须先评审并登记 ADR。

---

## 验收自检清单

- [ ] 文档头包含版本、日期、状态、适用范围、关联文档、唯一事实来源声明。
- [ ] §1 给出安全目标（可验证判据）、范围/范围外、与基线 §9 的逐字对应关系。
- [ ] §2 给出安全假设（单机单用户、本机可能中毒/多用户共享、无云端业务服务器）与信任边界图。
- [ ] §3 资产清单覆盖 AI API Key、本地令牌、用户提示词/回答、数据库、日志、安装包，且每项含存储位置、保护手段、泄露影响。
- [ ] §4 STRIDE 简表六类齐全（场景/影响/缓解/残余风险），并覆盖 7 个重点威胁（本地恶意进程、XSS、其他网页/进程访问本地端口、日志泄露、供应链投毒、安装包篡改、屏幕共享误暴露）。
- [ ] §5 含密钥生命周期 mermaid sequenceDiagram（录入→存储→使用→更新→删除），并说明明文只在 Java 内存与 CredMan、渲染/主进程/DB/日志均无明文、GET 仅 `hasCredential/keyHint`。
- [ ] §6 含 JNA `Advapi32Util.credRead/credWrite/credDelete`、`CRED_TYPE_GENERIC`、`Persist.LOCAL_MACHINE`、用户名、target 命名、错误码映射（含 `CONFIG_CREDENTIAL_WRITE_FAILED` 等）、并发与清理、DPAPI 降级（`CryptProtectData`/`CryptUnprotectData`、文件路径、用户级、降级提示）。
- [ ] §7 含 127.0.0.1 绑定、32B 令牌每启动及后端重启轮换、常量时间比较、令牌不落盘/不写日志、CORS 允许列表、Origin 校验、端口占用与劫持风险，并说明不做端口白名单的原因与风险。
- [ ] §8 含 webPreferences 全量、preload 最小暴露、IPC 参数校验、导航/新窗口拦截、外链允许列表、禁用 remote/webview、生产/开发 CSP 字符串、依赖完整性。
- [ ] §9 含 AI 输出 XSS 防护（DOMPurify、markdown-it `html:false`、链接协议白名单、远程图片不加载）、剪贴板安全、渲染进程不持有 Key。
- [ ] §10 含脱敏规则（`sk-*`、`Bearer *`、`x-api-key`、令牌、路径用户名）、日志级别、提示词默认不记录、`ai_call_log` 不含内容、保留期与用户可删除。
- [ ] §11 含 lock 文件/`npm ci`、Maven 版本锁定、禁止未知 postinstall、Electron/JDK 下载校验建议、未签名安装包 SmartScreen 风险与 SHA-256 校验方式。
- [ ] §12 列出禁止实现的功能清单及原因，并给出代码审查强制检查点（`setContentProtection`/隐藏窗口/进程注入等命中即拒绝）。
- [ ] §13 含 ST-001 起的安全测试用例表（验证方法 + 期望结果），§14 为安全验收清单，§15 为漏洞响应流程与安全联系人占位。
- [ ] 全文未新增未登记错误码、未修改 IPC 通道名、未改变端口/路径/版本等基线参数。
- [ ] 未覆盖细节均以 `> 设计补充：` 标注；无与基线冲突表述；未虚构开发/测试结果。
- [ ] 文末存在本"验收自检清单"。
