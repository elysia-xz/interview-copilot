# 文档审查报告：AI-INTEGRATION / ELECTRON / SECURITY

> **审查角色**：平台组文档审查员（review-ai）
> **审查日期**：2026-11-30
> **唯一事实来源**：`docs/_design-baseline.md`（v0.1.0，555 行，已完整读取）
> **被审文档**：`docs/AI-INTEGRATION.md`（1755 行）、`docs/ELECTRON.md`（1585 行）、`docs/SECURITY.md`（1344 行），均已完整读取
> **行号说明**：文内行号均由 read/grep 实测定位（基线行号以 `_design-baseline.md` 为准），非估算。
> **约束**：本次审查未修改任何被审文档或其他文件（仅新建本报告）。

---

## 1. 结论

**FAIL（不通过，需修复 P1 后复审）。**

| 级别 | 数量 | 说明 |
|---|---|---|
| P0 | 0 | 未发现直接写入产品红线能力、或强制错误实现基线的 P0 缺陷 |
| P1 | 5 | 安全控制跨文档冲突、生产调试口暴露令牌、Key 明文传输/落库路径、preload 契约不一致 |
| P2 | 9 | 行为口径/落盘策略/配置取值等不一致与文档缺陷 |

总体判断：三篇文档对基线 §4/§5/§7/§8/§9/§11 的**显式常量**（端口、路径、CSP、CredMan、超时重试、SSE 事件名、错误码、供应商 base_url、打包配置）基本逐字对齐，基线 §13 必备内容齐全；但存在 5 处 P1 级冲突（涉及令牌生命周期、Key 传输/存储、生产调试面、preload 契约），必须修复并与基线同步登记后方可冻结。

---

## 2. 问题表

| 编号 | 级别 | 文件:行号 | 问题描述 | 基线依据 | 建议修复 |
|---|---|---|---|---|---|
| C-01 | P1 | ELECTRON.md:361、518、532；SECURITY.md:684 | **崩溃恢复令牌语义冲突**：ELECTRON 规定 Java 崩溃重启时重新端口探测并**重新生成令牌**、渲染层按 READY 刷新 endpoint；SECURITY 明确"复用当前启动令牌（同一应用生命周期内不轮换），重启仅重建后端进程"。两处均为"设计补充"，但互相矛盾，且影响令牌生命周期与鉴权实现 | 基线 §9.3（L430）"32B 随机令牌每启动轮换"；§4「崩溃恢复」L206 | 二选一并登记 ADR：建议按 ELECTRON（每次 Java 重启重新生成并刷新 endpoint，安全性更高）；若采纳 SECURITY，则须在基线 §14 登记并同步 AI/ARCHITECTURE 相关描述 |
| C-02 | P1 | AI-INTEGRATION.md:1596；SECURITY.md:661、664 | **供应商端点明文 HTTP 放行冲突**：AI-INTEGRATION 称"仅通过 HTTPS 发往供应商；本地/自建端点允许 `http://127.0.0.1` 或用户自担风险的**局域网地址**"；SECURITY 明确 `base_url` 仅允许 `https://`，仅 `ICP_ENV=dev` 且目标为 loopback 的测试桩可放行 `http://`，生产构建不得存在该分支。同一行内"仅 HTTPS"与"允许局域网"自相矛盾，按 AI 实现会使 API Key 经明文 HTTP 暴露 | 基线 §4 拓扑图 L196"AI 适配器 → 外部供应商 HTTPS"；§9.1 L428 | 删除局域网明文放行；生产仅 https，dev 仅 loopback 测试桩；AI-INTEGRATION 改为"仅 HTTPS（dev 测试桩 loopback 例外，与 SECURITY §7.4 一致）" |
| C-03 | P1 | ELECTRON.md:749、781、840、1558；SECURITY.md:733 | **preload 契约方法名不一致**：ELECTRON 定义 `window.icp.backend.onStatus(cb)` 并在映射规则/自检清单中反复使用；SECURITY 白名单表写作 `onBackendStatus(cb)`（DEVELOPMENT.md:558 亦用 `onStatus`）。基线要求 IPC 通道名与 preload API 在 ELECTRON/SECURITY/DEVELOPMENT 一致，该差异会直接导致实现分歧或 E2E 断言失败 | 基线 §5 L213（preload 白名单/命名规则）；§15.5 L548（IPC 与 preload 一致性） | 以 ELECTRON §7.2 为准统一为 `onStatus`（事件通道名不变）；SECURITY §8.2 与任何引用处同步修正 |
| C-04 | P1 | ELECTRON.md:1466、1491-1492（对照 ELECTRON.md:1158；SECURITY.md:842、§3.3 L201） | **生产排障指引削弱令牌防护**：ELECTRON 明确文档化"打包后 `Interview Copilot.exe --inspect=9229`"及生产用 `--remote-debugging-port=9222` 调试渲染层；主进程内存持有令牌、渲染进程内存持有令牌，二者均可被调试协议读取。该指引与同文 `devTools:false` 的设立理由（"防止用户/恶意页面打开调试器读取内存中的 token"）及 SECURITY 建议关闭 `EnableNodeCliInspectArguments`/`EnableNodeOptionsEnvironmentVariable` 的 fuses 相冲突 | 基线 §9.3 L430（令牌不落盘/不写日志、进程内最小暴露）；§9.4 L431；SECURITY §3.3 L201（日志/DevTools 面板不得出现令牌） | 明确生产禁用 `--inspect`/`--remote-debugging-port`；排障改用日志与"用户显式授权的调试构建"；如需保留，登记 ADR 并在 SECURITY §4.4 登记风险 |
| C-05 | P1 | AI-INTEGRATION.md:482、590、1611；SECURITY.md:200 | **`extra_headers` 承载 `api-key` 头与"Key 禁入 extra_headers"自相矛盾**：AI-INTEGRATION 建议"部分自建网关要求 `api-key` 头而非 `Authorization`，此时通过 `extra_headers` 配置，但 Key 仍不得写入 `extra_headers`"——按网关要求实现只能把 Key 放入 extra_headers，而 `ai_provider.extra_headers` 是 DB TEXT 列，将造成 Key 明文落库；SECURITY §3.3 明确 `extra_headers` 属"禁止出现位置"，基线要求 DB/日志无明文 | 基线 §9.1 L428（DB 无明文、仅 `credential_ref`/`key_hint`）；§6.1 `extra_headers` 列；SECURITY §3.3 L200 | 明确协议头注入由适配器完成：从 `CredentialService` 解析 Key 后按协议写 `Authorization`/`x-api-key`/`api-key`；`extra_headers` 仅允许非密头部，并在 §17.1 补充说明与校验 |
| C-06 | P2 | ELECTRON.md:516、518-526、1445；SECURITY.md:684 | **崩溃提示形态与基线不一致**：基线要求 Java 异常退出时"主进程弹窗提示 + 最多 3 次自动重启"；ELECTRON 首次/前两次崩溃仅广播 `STARTING` 与"悬浮 Toast/状态条"，仅 3 次全部失败后弹对话框。另 ELECTRON:533"稳定运行 30 s 后重启计数清零"与基线"最多 3 次"口径未澄清（SECURITY 亦未提重置） | 基线 §4 L206 | 按基线保留首次崩溃的弹窗提示（或登记 ADR 说明改用状态条的理由）；在 §5.5 明确"最多 3 次"是突发窗口还是生命周期上限 |
| C-07 | P2 | ELECTRON.md:1150、1157（对照 ELECTRON.md:106）；SECURITY.md:718 | **`backgroundThrottling` 取值相反**：ELECTRON 两窗口共用同一 webPreferences 且设为 `false`（悬浮窗首帧需要），SECURITY §8.1 表格写 `true`（默认）。二者不能同时成立，且 SECURITY 自检要求"两窗口 webPreferences 一致" | 基线 §9.4 L431（webPreferences 加固项须统一）；§13 L508（ELECTRON 与基线 §4/§5/§11 一致） | 统一取值：建议 `false` 并同步 SECURITY（附理由）；若按窗口差异化，须在两文档写清主窗/悬浮窗差异并接受评审 |
| C-08 | P2 | SECURITY.md:985、1229；ELECTRON.md:479 | **日志轮转行为冲突**：SECURITY 称"建议 7 天或 10 MB 轮转，轮转策略在 electron-log/logback 配置中实现；不无限增长"，并在 §14.5 验收清单要求"日志轮转/保留策略生效"；ELECTRON 明确"V0.1 不做 `server.log` 轮转，若后续需要列入技术债" | 基线 §9.7 L434（脱敏与隐私）；§11 L458（主进程日志目录在 asar 外） | 明确 V0.1 是否轮转：若不做，SECURITY 改为"规划/建议"并移除验收勾选项；若做，ELECTRON §5.3 与 DEPLOYMENT 同步 |
| C-09 | P2 | ELECTRON.md:1234-1239、1263；SECURITY.md:817、640 | **开发 Origin/CSP 集合不一致**：ELECTRON `CSP_DEV` 在 `connect-src` 额外放行 `http://127.0.0.1:5173 ws://127.0.0.1:5173`；SECURITY 开发 CSP 仅 `http://localhost:5173 ws://localhost:5173`，且 CORS 白名单也仅 `http://localhost:5173`（基线仅要求 dev 放宽 connect-src）。若 dev server 实际以 127.0.0.1 呈现，SECURITY 的 CORS 会拒绝请求 | 基线 §9.5 L432（开发仅放宽 connect-src）；§9.3 L430（CORS 允许列表） | 统一 dev allowlist（`http://localhost:5173` + ws）并抽到 shared 常量，删除多余 127.0.0.1:5173 或同步 CORS；两文档字符串逐字一致 |
| C-10 | P2 | ELECTRON.md:380 与 445-452 | **`ICP_JAVA_BIN` 传递表述与代码矛盾**：ELECTRON:380 称"`ICP_JAVA_BIN` 只影响主进程选择 java 可执行文件，**不传给 Java**"；但 §5.2 spawn 的 `env` 以 `{...process.env, ...}` 展开，父进程若设置 `ICP_JAVA_BIN` 会被透传给 Java；基线环境变量表亦无此变量 | 基线 §4 L203（主进程→Java 环境变量清单） | spawn 前构造过滤后的 env（剔除 `ICP_JAVA_BIN` 及非清单变量），或修正 380 行表述并说明透传无敏感影响 |
| C-11 | P2 | AI-INTEGRATION.md:1654 | **`usage` 事件散发规则语句残缺、口径矛盾**：原文"`usage` 可能缺失（供应商未返回且服务端估算后仍发？——V0.1 统一：能估算即发 `usage`，无法估算（无内容且无请求体）则不发）"含未定稿标记"？——"，与 §10.1/§10.4、§18.1 的"供应商优先/估算"表述无法直接落地 | 基线 §7.3 L351-352（`usage` 事件字段）；§8 L419（估算规则） | 改写为确定规则："供应商返回 usage 或可估算时发送 `usage`（`totalTokens=prompt+completion`）；估算标记不通过 SSE 暴露"；并与 §10.4 对齐 |
| C-12 | P2 | SECURITY.md:709；ELECTRON.md:1160 | **SECURITY 列出 Electron 45 已移除的 `enableRemoteModule`** 作为 webPreferences 配置项，ELECTRON 明确"Electron 45 无此选项，遗留配置会被静态检查拦截"；两文档对同一加固项表述相反 | 基线 §9.4 L431（禁用 remote 模块） | SECURITY 删除该行或标注"Electron 45 已移除，无需配置，代码评审禁止出现" |
| C-13 | P2 | AI-INTEGRATION.md:1594；SECURITY.md:589、597 | **CredMan 失败降级流程不一致**：AI-INTEGRATION 写"失败降级 DPAPI 文件"（隐式自动降级）；SECURITY 要求"默认禁止保存，仅在用户明确确认后走 DPAPI 降级"并持续展示降级状态。基线只要求"降级并明示状态"，SECURITY 为加严 | 基线 §9.2 L429 | 在 AI-INTEGRATION §17.1 同步"用户确认 + 设置页明示降级状态"；或将 SECURITY 的加严标注为设计补充并统一措辞 |
| C-14 | P2 | ELECTRON.md:477（对照 SECURITY.md:944-954） | **主进程兜底脱敏清单不完整**：ELECTRON §5.3 只列 `sk-…`、`Bearer …`、`x-api-key` 三类，未含 SECURITY §10.2 的 `X-ICP-Token`、64 位 hex 令牌、`C:\Users\<用户名>` 等规则；若实现者照抄该清单，令牌可能漏脱敏进 `main.log`（虽 12.5 行指向 SECURITY，但两处表述不一致） | 基线 §9.3 L430（令牌不写日志）、§9.7 L434 | §5.3 改为"统一使用 SECURITY §10.2 的日志 appender 脱敏规则"，删除不完整清单或补全 |

> 计数：P0 = 0；P1 = 5（C-01…C-05）；P2 = 9（C-06…C-14）。

---

## 3. 关键常量核对表

| # | 常量/契约 | 基线 | 核对结果 | 证据行号 |
|---|---|---|---|---|
| K-01 | 默认端口 18765，回退 18766–18774（最多 10 次） | §4 L200 | 一致（回退区间本身为 9 个端口、"最多 10 次"含默认端口，表述有歧义，系继承基线原文；见 N-01） | ELECTRON.md:145、205、288、356；SECURITY.md:615-616 |
| K-02 | API Base `/api/v1`、`127.0.0.1` | §7 L279-280 | 一致 | ELECTRON.md:89、318；SECURITY.md:619；AI-INTEGRATION.md:91、850 |
| K-03 | 鉴权头 `X-ICP-Token`（`/health` 除外） | §7 L280 | 一致 | ELECTRON.md:124、208、368、376；SECURITY.md:629、646；AI-INTEGRATION.md:91、1638 |
| K-04 | `ICP_DATA_DIR`/`ICP_PORT`/`ICP_LOCAL_TOKEN`/`ICP_LOG_DIR`/`ICP_ENV` | §4 L203 | 一致（`ICP_JAVA_BIN` 传递问题见 C-10） | ELECTRON.md:372-378；SECURITY.md:626-628、940 |
| K-05 | 数据目录 `%APPDATA%\InterviewCopilot`（dev 后缀 `-dev`） | §4 L202 | 一致 | ELECTRON.md:51、338-350；SECURITY.md:175、935、940 |
| K-06 | Java spawn：`java -jar`、env 注入、不进 argv | §4 L204、§4 L191 | 一致 | ELECTRON.md:441-463 |
| K-07 | `/health` 轮询 250 ms、超时 45 s | §4 L204 | 一致 | ELECTRON.md:147、207、484、498、318 |
| K-08 | 退出 `admin/shutdown` → ≤5 s → `taskkill /PID <pid> /T /F` | §4 L205 | 一致（shutdown 请求 3 s 超时为补充） | ELECTRON.md:542-544；SECURITY.md:681 |
| K-09 | IPC 通道名（`icp:*` 15 个）与 preload 白名单 | §5 L213-231 | 通道名一致；preload 方法名不一致（C-03） | ELECTRON.md:647-663、740-770；SECURITY.md:725-743 |
| K-10 | 主窗口 1280×820（最小 1024×680）；悬浮窗 520×420（380×260–900×720、skipTaskbar:false） | §5 L233 | 一致 | ELECTRON.md:892-893、920-921、923-924、1566；SECURITY.md:1119 |
| K-11 | 快捷键 `CommandOrControl+Shift+Space`/`CommandOrControl+Shift+Enter` | §6.2 L268 | 一致 | ELECTRON.md:1046-1049、1568；SECURITY.md:346 |
| K-12 | 生产 CSP 字符串 | §9.5 L432 | **逐字一致**（两文档均与基线同串） | ELECTRON.md:1257；SECURITY.md:800 |
| K-13 | CredMan target `InterviewCopilot:ai-provider:<providerCode>`、`CRED_TYPE_GENERIC`、`Persist.LOCAL_MACHINE`、用户名 `interview-copilot` | §9.1 L428 | 一致 | SECURITY.md:515-518、527-529；AI-INTEGRATION.md:1594 |
| K-14 | DPAPI 降级路径 `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`（用户级） | §9.2 L429 | 一致 | SECURITY.md:599、245；AI-INTEGRATION.md:1594 |
| K-15 | 令牌 32B 随机、每启动轮换 | §9.3 L430 | 启动时一致；崩溃重启语义冲突（C-01） | ELECTRON.md:365；SECURITY.md:625-626、684 |
| K-16 | 超时 10 s / 30 s / 60 s / 300 s | §8 L416 | 一致 | AI-INTEGRATION.md:930-937 |
| K-17 | 重试 ≤2 次、退避 500/1500 ms+抖动、429 尊重 Retry-After ≤10 s、流中断不重试 | §8 L417 | 一致 | AI-INTEGRATION.md:945-953、967-972 |
| K-18 | SSE 事件名 start/delta/reasoning/usage/done/error 及字段 | §7.3 L339-363 | 一致（ELECTRON 未自定义事件，仅描述 fetch+AbortController，无冲突） | AI-INTEGRATION.md:885-891、1638-1647；ELECTRON.md:92 |
| K-19 | 错误码枚举（22 项，含 `AI_*`/`CONFIG_*`） | §7.4 L365-391 | 一致（AI §9.4.1 全表逐项相同；SECURITY 仅用 `CONFIG_*`） | AI-INTEGRATION.md:997-1020；SECURITY.md:563-573 |
| K-20 | 供应商 code/protocol/base_url（5 个内置） | §6.2 L258-264 | 一致 | AI-INTEGRATION.md:453-459 |
| K-21 | jlink 模块清单 | §11 L457 | 三文档均只引用基线、未重写模块清单（无冲突；模块清单见 PRD/ARCHITECTURE/DEVELOPMENT） | ELECTRON.md:426、1402；SECURITY.md:1036 |
| K-22 | electron-builder：`appId`/`productName`/`artifactName`/NSIS/`asar`/`extraResources`/`deleteAppDataOnUninstall=false` | §11 L458 | 一致 | ELECTRON.md:1334-1378 |
| K-23 | 版本矩阵（Electron 45.5.0、electron-vite 6.0.0、Vue 3.5.46、TS 5.9.3） | §2.1 L51-87 | 一致 | ELECTRON.md:10；SECURITY.md:1320 |

---

## 4. 基线 §13 必备内容齐全性

| 文档 | 基线 §13 要求 | 核对结果 |
|---|---|---|
| AI-INTEGRATION.md | 适配器接口/类图、三种协议细节、流式归一化、重试/超时/取消、用量、上下文装配、提示词模板全文、供应商接入指南 | **齐全**：接口与类图 §2-3（L87-437）、协议 §4-7（L441-831）、归一化 §8（L833-921）、超时/重试/取消 §9（L924-1064）、用量 §10（L1068-1143）、上下文装配 §11（L1147-1245）、模板全文 §12（L1248-1369）、接入指南 §14（L1427-1473）；另含文档头与验收自检清单（L3-8、L1722-1750） |
| ELECTRON.md | 进程模型、启动/退出时序图、IPC 契约表、窗口/悬浮窗、快捷键、托盘、CSP、打包、目录结构 | **齐全**：进程模型 §2（L58-127）、启动时序 §4（L260-415）、退出 §6（L571-638）、IPC §7（L641-881）、窗口 §8（L884-1006）、快捷键 §10（L1040-1099）、托盘 §11（L1102-1123）、CSP §12（L1127-1283）、打包 §14（L1328-1424）、目录 §3（L130-256）；含验收自检清单（L1533-1585） |
| SECURITY.md | 威胁模型（STRIDE 简表）、密钥生命周期、CredMan/DPAPI、令牌、CSP、日志脱敏、产品红线落地、供应链、漏洞处置 | **齐全**：威胁模型 §4（L212-364，STRIDE 六类+7 个重点威胁）、密钥生命周期 §5（L366-507）、CredMan/DPAPI §6（L509-605）、令牌 §7（L608-693）、CSP §8.7（L795-824）、日志脱敏 §10（L928-999）、产品红线 §12（L1081-1135）、供应链 §11（L1001-1079）、漏洞处置 §15（L1254-1296）、安全验收清单 §14（L1187-1252）；含验收自检清单（L1326-1344） |

结论：三篇文档均满足基线 §13 的必备内容与写作要求（中文、mermaid、头部元信息、末尾自检清单、无虚构开发/测试结果）——**PASS**。

---

## 5. 安全审查专项结论

| 审查项 | 结论 | 证据 |
|---|---|---|
| 是否出现违规能力描述（启用 `setContentProtection`、录屏隐藏、隐藏进程、注入、自动代答） | **无违规描述**：三文档均将红线作为禁令并给出检索检查点；AI 模板显式拒绝伪装/规避监考，无自动代答设计 | SECURITY.md:1083-1095、1097-1114；ELECTRON.md:1009-1037；AI-INTEGRATION.md:1280、1317、1339、1626-1630 |
| 令牌是否可能泄露到日志/DB/前端 | **设计上受控但存在缺口**：令牌仅经 preload 到渲染内存、不落盘；但 C-04（生产调试口可读内存令牌）、C-14（main.log 脱敏清单缺口）需修复 | ELECTRON.md:124、366-368；SECURITY.md:176、628-633；对照 C-04/C-14 |
| Key 是否可能泄露到日志/DB/前端 | **设计上受控但存在缺口**：Key 仅 Java 内存+CredMan/DPAPI；但 C-02（局域网明文 HTTP）与 C-05（extra_headers 配置 api-key 头）会形成泄露路径 | AI-INTEGRATION.md:1594-1597、1458；SECURITY.md:478-497、200；对照 C-02/C-05 |
| CSP 是否与 SSE（fetch + ReadableStream + 自定义头）兼容 | **兼容**：生产 `connect-src 'self' http://127.0.0.1:*` 覆盖本地后端任意端口，fetch/SSE 不受限制；dev 额外放行 Vite HTTP/WS；SSE 使用 `Cache-Control: no-cache`/`X-Accel-Buffering: no` 与心跳，与 CSP 无冲突 | ELECTRON.md:1257、1263、1270；SECURITY.md:800、817；AI-INTEGRATION.md:1564 |

---

## 6. 非阻塞改进建议

- **N-01 端口区间措辞勘误**：`18766–18774` 为 9 个回退端口，"默认 18765 + 回退 9 个 = 最多 10 次尝试"；建议三文档统一表述，并要求基线 §4 L200 同步勘误（当前 ELECTRON.md:356 与 SECURITY.md:616 承袭歧义）。
- **N-02 AI-INTEGRATION §5.5 规则 8 与 §5.7 的边界**：规则 8 称"连接正常关闭即产出 `Completed(finishReason)`"，而 §5.7 明确无 `finish_reason` 的关闭为 `AI_STREAM_INTERRUPTED`；建议改写规则 8，避免实现者把异常关闭当正常结束（AI-INTEGRATION.md:549、575）。
- **N-03 设计补充的 ADR 治理**：AI §19 登记 21 项、ELECTRON/SECURITY 多处"评审确认后回填基线"（ELECTRON.md:413、533；SECURITY.md:684），其中 C-01 已构成语义偏离基线；建议建立"基线 §14 ADR 跟踪表"，对**改变基线语义**的补充强制登记（基线文件头 L8 亦有此要求）。
- **N-04 `done.finishReason=error` 的例外说明**：基线 §7.3 允许 `error` 枚举，但 AI §8.2 声明"`error` 与 `done` 互斥"；建议在 §8.2 加注"仅取消之外的上游错误结束异常场景可用 `done(error)`"（AI-INTEGRATION.md:888、1653）。
- **N-05 SECURITY 错误映射与基线错误码表的关系**：§6.4 中"删除时凭据不存在→200（幂等）""DPAPI 解密失败→`CONFIG_KEY_UNAVAILABLE`"属映射补充而非新增错误码，建议在表下注明"未新增枚举"，便于与基线 §7.4 一致性审查（SECURITY.md:564、571）。
- **N-06 文档可验证性**：建议为 K-12/K-13/K-16/K-17 等常量在三文档间建立"逐字比对清单"（或 CI 脚本），防止后续修改单文档造成漂移；本次审查发现的 C-02/C-03/C-07/C-09 均属此类。

---

## 7. 审查方法与声明

1. 已完整读取基线（555 行）与三篇被审文档（分别 1755/1585/1344 行），并使用 grep 对全部引用常量、通道名、错误码、路径做二次定位；报告内所有行号均来自实际读取结果。
2. 本次审查只评价文档一致性与安全设计，不评价尚未发生的开发/测试结果；三文档均未虚构已完成结果。
3. 未修改任何被审文档或其他文件；仅新建本报告 `docs/_review/review-ai.md`。
4. 复审建议：修复 C-01…C-05 后，按第 3 节常量表逐项回归，并确认 C-06…C-14 的处理方式（修复或登记 ADR/风险接受）。

---

## 8. 复审结论

> **复审日期**：2026-11-30（第二轮）
> **复审范围**：仅核对 C-01…C-14 的消除情况，并抽查第 3 节关键常量无回归；未扩大范围。
> **复审依据**：基线已于本轮新增 ADR-017（L539，后端重启令牌轮换）与 ADR-018（L540，供应商端点 HTTPS-only），作为 C-01/C-02 的基线级登记。
> **总体结论：PASS**。C-01…C-14 共 14 项全部消除（14/14 PASS），关键常量抽查无回归，未发现新增 P0/P1；遗留项 **0**。

### 8.1 逐项核对

| 编号 | 原级别 | 结果 | 当前证据（修复后行号） | 核对说明 |
|---|---|---|---|---|
| C-01 | P1 | **PASS** | ELECTRON.md:361、536、552；SECURITY.md:628、686、687；_design-baseline.md:539（ADR-017） | ELECTRON 与 SECURITY 统一为"每次后端进程（含崩溃恢复）重启均重新探测端口、重新生成 32B 令牌、渲染层按 READY 刷新 endpoint"；基线 ADR-017 已登记，语义一致且更安全 |
| C-02 | P1 | **PASS** | AI-INTEGRATION.md:1598、1508；SECURITY.md:663、667；_design-baseline.md:540（ADR-018） | AI-INTEGRATION 已改为"`base_url` 仅 https，dev+loopback 测试桩唯一例外"；与 SECURITY 逐字对齐，明文 HTTP 路径消除 |
| C-03 | P1 | **PASS** | ELECTRON.md:769、860、1580；SECURITY.md:735 | SECURITY preload 白名单已改为 `onStatus(cb)` 并注明与 ELECTRON §7.2 一致；preload 契约统一 |
| C-04 | P1 | **PASS** | ELECTRON.md:1301、1487-1489、1514、1563；SECURITY.md:844 | 生产安装包明确不保留 Node inspector/远程调试协议；fuses 按 SECURITY 建议列入；调试协议仅限开发构建/负责人授权的内部调试构建且不得分发；§16 生产排障改为日志 |
| C-05 | P1 | **PASS** | AI-INTEGRATION.md:259、482、490、592、1600；SECURITY.md:200 | 鉴权头统一由适配器从 `CredentialService` 注入；`extra_headers` 仅允许非密头部，服务端保存/更新时校验并拒绝敏感头名（含 `api-key`/`x-api-key`/`Authorization`），DB 明文 Key 路径消除 |
| C-06 | P2 | **PASS** | ELECTRON.md:528、532、536、549-550、1466、1573 | 恢复为基线口径"首次异常退出即弹窗 + 最多 3 次自动重启（2/5/10 s）"；并明确"最多 3 次"为连续失败计数、稳定 30 s 清零，与基线 §4 L206 一致 |
| C-07 | P2 | **PASS** | ELECTRON.md:1170；SECURITY.md:720 | SECURITY 已改为 `backgroundThrottling:false` 并注明"与 ELECTRON.md 一致"，两窗口共用同一 webPreferences 成立 |
| C-08 | P2 | **PASS** | SECURITY.md:987、1231；ELECTRON.md:495 | SECURITY 已改为"V0.1 不做轮转，轮转属后续规划"，验收清单同步移出 V0.1；与 ELECTRON 一致 |
| C-09 | P2 | **PASS** | ELECTRON.md:1254-1257、1282、1290、1317；SECURITY.md:819、642 | ELECTRON `CSP_DEV` 已删除 `127.0.0.1:5173`，仅保留 `localhost:5173` + `ws://localhost:5173`，与 SECURITY 开发 CSP/CORS 逐字一致 |
| C-10 | P2 | **PASS** | ELECTRON.md:441-479 | spawn 前按白名单构造 `childEnv`（系统变量白名单 + 基线 5 个 `ICP_*`），不再展开 `process.env`；`ICP_JAVA_BIN` 明确不传给 Java |
| C-11 | P2 | **PASS** | AI-INTEGRATION.md:1657、1654 | `usage` 发送规则已改写为确定语义（供应商返回或可估算即发、无法估算不发、不暴露 `estimated`）；未定稿标记已删除，且与 §10.4/§18.1 对齐 |
| C-12 | P2 | **PASS** | SECURITY.md:723 | SECURITY 已注明 `enableRemoteModule` 不作为配置项列出（Electron 45 已移除），与 ELECTRON 表述冲突消除 |
| C-13 | P2 | **PASS** | AI-INTEGRATION.md:1596；SECURITY.md:591、599 | AI-INTEGRATION 已同步"默认禁止保存、仅用户明确确认后降级 DPAPI、持续展示降级状态"，与 SECURITY §6.6/§6.7 一致 |
| C-14 | P2 | **PASS** | ELECTRON.md:493 | ELECTRON §5.3 已改为统一引用 SECURITY §10.2 的 appender 脱敏规则（含 `X-ICP-Token`、64 位 hex、路径用户名），不再维护不完整清单 |

### 8.2 关键常量回归抽查（修复未引入回归）

| 抽查项 | 结果 | 证据（修复后行号） |
|---|---|---|
| 端口 18765 / 回退 18766–18774 | 无回归 | ELECTRON.md:145、356；SECURITY.md:617-618、1205 |
| `/api/v1` + `X-ICP-Token`（`/health` 除外） | 无回归 | ELECTRON.md:89、208；SECURITY.md:621、631；AI-INTEGRATION.md:1643-1649 |
| 5 个 `ICP_*` 环境变量与注入方式（不进 argv） | 无回归 | ELECTRON.md:374-378、455-460、475 |
| 数据目录 `%APPDATA%\InterviewCopilot`（dev `-dev`） | 无回归 | ELECTRON.md:374；SECURITY.md:175、177、942 |
| `/health` 250 ms / 45 s | 无回归 | ELECTRON.md:147、207、500、514 |
| 退出 `admin/shutdown` → ≤5 s → `taskkill /PID /T /F` | 无回归 | ELECTRON.md:562、564；SECURITY.md:684 |
| IPC 通道 15 行（与基线 §5 逐字） | 无回归 | ELECTRON.md:669-683 |
| 窗口 1280×820 / 最小 1024×680；悬浮窗 520×420 / 380×260–900×720 | 无回归 | ELECTRON.md:201-202、912-913、940-941 |
| 快捷键 `CommandOrControl+Shift+Space` / `+Shift+Enter` | 无回归 | ELECTRON.md:1066-1069、1590 |
| 生产 CSP 字符串（与基线 §9.5 逐字） | 无回归 | ELECTRON.md:1250-1252、1276；SECURITY.md:802 |
| CredMan target/`CRED_TYPE_GENERIC`/`Persist.LOCAL_MACHINE`/用户名 | 无回归 | SECURITY.md:63、517-520；AI-INTEGRATION.md:1596 |
| DPAPI 降级路径（用户级） | 无回归 | SECURITY.md:601；AI-INTEGRATION.md:1596 |
| 令牌 32B + 轮换边界 | 无回归（语义已按 ADR-017 澄清） | ELECTRON.md:366、376；SECURITY.md:627-628 |
| 超时 10/30/60/300 s、重试 ≤2（500/1500 ms）、Retry-After ≤10 s | 无回归 | AI-INTEGRATION.md:930-953、969-974 |
| SSE 事件 6 个（start/delta/reasoning/usage/done/error）及字段 | 无回归 | AI-INTEGRATION.md:1643-1650 |
| 错误码 22 项（与基线 §7.4 逐项一致） | 无回归 | AI-INTEGRATION.md:1001-1022；基线 `_design-baseline.md`:369-390 |
| 5 个内置供应商 code/protocol/base_url | 无回归 | AI-INTEGRATION.md:455-459 |
| electron-builder 配置（appId/productName/artifactName/NSIS/asar/extraResources） | 无回归 | ELECTRON.md:1355-1357、1369、1396、1596 |

### 8.3 遗留项与非阻塞观察

- **遗留项：0**（C-01…C-14 全部修复，未发现新增 P0/P1/P2 缺陷；关键常量无回归）。
- **O-01（非阻塞）**：AI-INTEGRATION.md:490 规定自建网关 `api-key` 头"由适配器在协议实现内注入"，但未定义用户如何选择该鉴权形态（无 DB 字段/配置开关）；建议实现阶段明确触发方式（如按 provider 约定或受控配置），不影响本次 PASS。
- **O-02（范围外提示，不计入遗留）**：`DATABASE.md:1061` 仍写"日志轮转 7 天或 10 MB×5"，与 SECURITY.md:987 修订后的"V0.1 不轮转"口径不一致；该文件不在本次三文档复审范围，建议由 DATABASE 负责人同步。

### 8.4 复审签署

三份被审文档已按第一轮报告完成修复，复审通过（PASS）。建议进入基线冻结流程；O-01/O-02 作为非阻塞项跟踪，不阻塞冻结。
