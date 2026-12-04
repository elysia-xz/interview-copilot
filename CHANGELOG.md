# 更新日志（Changelog）

本文件记录 Interview Copilot 的版本变更，格式遵循 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循[语义化版本](https://semver.org/lang/zh-CN/)（`主版本.次版本.修订号`）。

> 只记录**已经交付并通过验收**的内容。计划中的能力（模拟面试全流程、知识库 RAG、笔试专项、云同步、账号体系、
> 自动更新、代码签名、macOS/Linux）**不在任何已发布版本中**，不得当作已完成。

---

## [Unreleased]

### Fixed（修复）

- **SSE 端点错误无法读到真实原因**（D-122）：供应商未配置 API Key 等可预期错误发生时，界面只显示 `COMMON_INTERNAL_ERROR / 请求失败（HTTP 500）`。原因是 SSE 客户端只声明 `Accept: text/event-stream`，后端返回 JSON 错误信封时内容协商失败、退化为容器级 500 空响应体。现由后端在写出 SSE 响应头前**直接写 JSON 错误信封**，前端同时接受 `application/json`；界面会准确显示如「该供应商尚未配置 API Key」与错误码 `CONFIG_KEY_UNAVAILABLE`。
- **API Key 会被测试运行清空**（D-124，数据丢失）：启动时的"孤儿凭据清理"会枚举**全局** Windows 凭据库，
  删除"当前数据库里不存在的供应商"凭据；而后端测试用临时数据目录启动、供应商列表为空，
  于是把真实安装环境保存的 Key 一并删除（表现为"密钥莫名消失、每次跑完测试都要重配"）。
  现改为**默认干跑**（只记录不删除），真正清理需显式设置 `icp.credential.orphan-cleanup-delete=true`。- **单元测试偶发 worker 崩溃**（D-123）：Windows + Node 24 下 jsdom 偶发 `0xC0000005`，表现为 `Worker exited unexpectedly`。测试改用 `forks` 池并限制并发，连续多轮全绿。

---

## [0.1.0] - 2026-12-03

首个公开版本（V0.1）。定位：**Windows 本地优先、透明合规的 AI 面试辅助桌面工具**。

### Added（新增）

**桌面与窗口**
- 主窗口（自绘标题栏、最小化/最大化/关闭、双击标题栏切换、最大化状态事件同步）
- 本地启动画面（`splash.html`，CSP 默认拒绝一切远程资源），后端就绪/失败后自动关闭
- 悬浮窗：无边框、可拖拽、可缩放（380×260–900×720，默认 520×420）、默认置顶、关闭即隐藏、几何持久化
- 系统托盘：`显示主窗口` / `显示悬浮窗` / `退出`；可通过设置关闭
- 全局快捷键：`Ctrl+Shift+Space`（显隐悬浮窗）、`Ctrl+Shift+Enter`（聚焦悬浮窗输入）；可在设置页录制修改、冲突回滚、恢复默认、退出自动注销
- 主题三态：跟随系统 / 浅色 / 深色；即时生效、重启保持、系统切换自动跟随
- 单实例运行；二次启动聚焦已有窗口
- 后端状态条与全局离线横幅（STARTING / FAILED / STOPPED），失败时可重试并打开日志目录

**AI 能力**
- 统一 Provider 适配层，支持三种协议：`OPENAI_COMPATIBLE`、`ANTHROPIC`、`GEMINI`
- 供应商管理：新增/编辑/删除、连通性测试（延迟 + 模型数）、模型列表同步、模型 CRUD、默认模型
- 内置 5 个供应商种子（OpenAI、DeepSeek、Anthropic、Gemini、自定义兼容端点）
- 流式问答（SSE）：`start` / `delta` / `reasoning` / `usage` / `done` / `error` 六类事件
- 取消生成、超时策略（连接 10 s / 首字节 30 s / 空闲 60 s / 总时长 300 s）、重试（≤2 次，退避 + 抖动）
- 多轮上下文（可配置条数）、提示词模板、会话与消息持久化

**界面**
- 问答页：流式渲染（24 字符 / 50 ms 批量刷新，Markdown 80 ms 节流）、停止生成、推理内容默认折叠
- Markdown 渲染：代码高亮（10 种常用语言）、代码块复制、XSS 三层防护
- 历史页：会话列表、搜索（300 ms 防抖）、置顶/归档/改名/删除/清空、增量加载与自动滚动
- 一键复制回答（`navigator.clipboard` + Electron 主进程降级通道）
- 设置页：主题、语言（zh-CN）、上下文条数、自动标题、隐私开关、悬浮窗透明度/置顶、托盘、快捷键、数据目录
- 关于页：版本/平台/Electron/Chromium/Node、数据与日志路径、**R-01–R-06 产品红线摘要**、开源许可说明

**工程与交付**
- Windows x64 NSIS 安装包：`InterviewCopilot-0.1.0-x64-setup.exe`（约 186 MB）
- 内置裁剪 JRE（jlink）与后端 `app.jar`，安装后无需用户自备 Java
- 数据目录 `%APPDATA%\InterviewCopilot`（SQLite + WAL + 日志 + 窗口状态）
- 一键质量门禁 `npm run verify`（lint / 版本一致性 / 后端测试 / 前端测试 / 覆盖率 / 构建 / 体积预算）
- Playwright E2E（真实 Electron + 真实后端，AI 上游用本地桩）：31 个用例
- 构建脚本：干净构建、版本一致性校验、SHA-256 校验和、产物体积门禁

### Changed（调整）

- 流式渲染参数集中到 `packages/shared/src/constants.ts`，消除三处魔法值
- 渲染产物按 `vendor-vue` / `vendor-element` / `vendor-markdown` 拆包；首屏主 chunk 从 524 KB 降至 **25.1 KB**
- 安装包加固：`files` 显式排除 `node_modules`（仅放行运行时依赖 `electron-log`），asar 从 77.78 MB 降至 **1.81 MB**，产物中第三方 `.map` 归零
- 启动期设置读取合并为一次请求，统一驱动托盘、原生主题与悬浮窗偏好

### Fixed（修复）

- 历史会话消息未桥接到问答页视图，导致"打开历史会话内容为空"
- 主窗口与悬浮窗标题相同（页面 `<title>` 覆盖），无法区分
- 主窗口保存窗口状态时覆盖 `floating` 几何，导致悬浮窗位置无法恢复
- 设置页调整悬浮窗透明度/置顶时**静默无效**（IPC 载荷字段与共享契约不一致）
- 主题初始化只尝试一次读取设置，后端就绪稍慢即"重启后丢失主题"
- 代码块「复制」按钮因注入时序问题从未出现
- `ErrorNotice` 的「重试」按钮因 Boolean prop 缺省值为 `false` 而从未显示
- 重复注册同一 IPC 通道导致主窗口不出现（启动即中断）
- **打包版启动即退出**：`splash.html` 未随构建产物复制
- 主题/供应商/历史等页面在慢速环境下偶发的测试竞态

### Security（安全）

- **API Key 仅存于 Windows 凭据管理器**（不可用时降级为 DPAPI 加密文件，需用户明确确认）；
  数据库只保存 `credential_ref` 与 `key_hint`（末四位），界面与日志均无明文
- 前端表单 Key 输入为 `type=password` 且**永不回填**；留空提交表示"不更换凭据"
- 后端仅绑定 `127.0.0.1`，除 `GET /health` 外所有请求必须携带 `X-ICP-Token`（每次启动/后端重启轮换）
- 生产 CSP 默认拒绝远程资源；Markdown 采用 `html:false` + DOMPurify 白名单 + 禁用图片外链
- 日志默认不记录提示词与回答内容（可在设置中显式开启，并提示泄露风险）
- **安装包未签名（ADR-011）**：首次运行 Windows SmartScreen 可能提示"未知发布者"，属预期行为；
  可用发布方提供的 `SHA256SUMS.txt` 校验完整性
- **产品红线**：不实现隐藏 AI 使用痕迹、规避监考、后台截屏/OCR、键鼠注入、窗口对录屏隐身等能力；
  不启用 `setContentProtection`；窗口标题与「AI 辅助」标识不可通过设置隐藏
- 默认卸载**不删除**用户数据（`deleteAppDataOnUninstall: false`）

### Known Issues（已知问题）

- **Windows 10 未实测**：仅在 Windows 11（10.0.26300）验证；Win10 21H2 为兼容目标
- **SmartScreen 实际拦截未实测**：本机未触发提示，"更多信息 → 仍要运行"路径未验证
- 仅 `OPENAI_COMPATIBLE` 做过**真实供应商**验证（探测/同步/流式问答）；`ANTHROPIC`、`GEMINI` 仅本地桩验证
- 凭据降级状态（CredMan vs DPAPI）在界面不可见（后端未提供状态端点）
- 日志目录暂无"一键打开"入口（需新增 IPC 通道并登记 ADR）
- 安装包约 186 MB（Electron + JRE + jar 固有体积）
- 两次构建的 SHA-256 不同（含构建时间戳），不做字节级可复现
- 无自动更新；跨版本回滚需手动卸载后安装旧包（用户数据保留）
- 真人键鼠操作、长时运行内存曲线未量化验证

### Upgrade Notes（升级说明）

- **V0.1 为首个版本**，无历史版本可升级；后续版本请遵循本节说明。
- **数据保留**：卸载默认保留 `%APPDATA%\InterviewCopilot`（数据库、日志、窗口状态）；
  重装后可继续使用原有会话与设置。如需彻底清理，请手动删除该目录。
- **数据库迁移**：由 Flyway 在启动时自动执行，无需手工操作；升级前建议备份上述数据目录。
- **回滚方式（V0.1 语义）**：卸载当前版本 → 安装旧版安装包 → 数据目录保持不变。
  V0.1 不含自动更新与降级迁移脚本，跨版本回滚的数据兼容性**未实测**。
- **凭据**：API Key 存于 Windows 凭据管理器（目标名形如 `InterviewCopilot:ai-provider:<code>`）；
  变更机器或用户账户后需重新输入 Key。

---

## 版本对照

| 版本 | 日期 | 说明 |
|---|---|---|
| 0.1.0 | 2026-12-03 | 首个公开版本 |
