# Interview Copilot

Windows 本地优先的 AI 面试与笔试辅助桌面应用（Electron + Vue 3 + Java 21 + SQLite）。

> **一句话定位**：在**面试方明确允许**的前提下，为求职者提供 AI 模拟面试、实时问答辅助、笔试训练与个人面试知识库的**本地优先**桌面工具。

> 版本变更、已知问题与升级说明见 [CHANGELOG.md](CHANGELOG.md)（当前版本 `0.1.0`）。

---

**V0.2 状态（2026-12-26）**：TASK-065～091 代码与自动化收口完成、**尚未发布 0.2.0**（版本仍 0.1.0；真实 STT 供应商/D10 与真实麦克风验收待做）。V0.2 增量契约（数据表/API/错误码/语音隐私）见 [docs/V0.2-IMPLEMENTATION.md](docs/V0.2-IMPLEMENTATION.md)。

## 产品红线（不可协商）

本项目**永久不实现**以下能力，任何 PR 出现即拒绝合并：

1. 隐藏 AI 使用痕迹、伪装人类作答、欺骗考官；
2. 规避监考、绕过考试检测、对抗屏幕录制/监考软件（**不启用** `setContentProtection` 等使窗口对录屏/共享不可见的能力）；
3. 隐蔽后台截屏、OCR 窃取题目、注入其他进程、模拟键鼠代替用户操作；
4. 任何"阅后即焚""对考官隐藏"类功能。

使用本产品前，用户须自行确认已获得面试方/考试方的明确授权。窗口交互透明可控，产品名与"AI 辅助"标识常显。

---

## 技术栈

| 层 | 技术 |
|---|---|
| 桌面端 | Electron 45.5.0、Vue 3.5.46、TypeScript 5.9.3、Element Plus 2.14.9、Tailwind CSS 3.4.19 |
| 构建 | electron-vite 6.0.0、Vite 8.4.0、electron-builder 26.18.0 |
| 后端 | Java 21、Spring Boot 3.5.16、MyBatis 3.0.5、Maven |
| 数据库 | SQLite 3（Flyway 11.7.2 迁移） |
| AI | 多供应商（OpenAI Compatible / OpenAI / Anthropic / Gemini / DeepSeek），SSE 流式 |
| 安全 | Windows Credential Manager（JNA）、127.0.0.1 绑定、contextIsolation |
| 架构 | Monorepo、模块化单体、本地优先、不依赖云端业务服务器 |

---

## 目录结构

```text
interview-copilot/
├── apps/
│   ├── desktop/          # Electron + Vue 3 桌面端（@interview-copilot/desktop）
│   │   ├── electron/     # 主进程：main/{windows,backend,ipc,security,store}、preload
│   │   └── src/          # 渲染进程：router/layouts/views/components/stores/services/composables/styles/types
│   └── server/           # Spring Boot 后端（Maven，不参与 npm workspace）
│       └── src/main/{java/com/interviewcopilot,resources}
├── packages/
│   └── shared/           # 前后端共享类型与常量（@interview-copilot/shared）
├── scripts/              # 开发与构建脚本（check-env.ps1 等）
├── docs/                 # 全部技术文档（见下方索引）
├── .editorconfig
├── .gitignore
├── package.json          # 根工作区（npm workspaces）
└── README.md
```

---

## 快速启动

**完整步骤以 [`docs/DEVELOPMENT.md`](docs/DEVELOPMENT.md) 为准**，此处只给最短路径：

```powershell
# 0) 若执行策略受限（Windows PowerShell 5.1 默认 Restricted）
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned

# 1) 检查环境（只读，不修改系统）
npm.cmd run check:env

# 2) 安装依赖（npm workspaces，一次装齐全仓库）
npm.cmd install

# 3) 启动开发（自动构建后端 jar 后启动 Electron）
npm.cmd run dev

# 4) 质量门禁（lint → 版本一致性 → 后端测试 → 前端测试 → 覆盖率 → 构建 → 产物体积）
npm.cmd run verify

# 5) 端到端测试（真实 Electron + 真实后端；AI 上游用本地桩，不访问外网）
npm.cmd run test:e2e

# 6) 构建 Windows 安装包（jar + 裁剪 JRE + 渲染层 + NSIS）
npm.cmd run build:installer
```

> 产物：`dist\InterviewCopilot-0.1.0-x64-setup.exe`（约 186 MB）+ `dist\SHA256SUMS.txt`。
> 安装、卸载、升级与 SmartScreen 说明见 [`docs/DEPLOYMENT.md`](docs/DEPLOYMENT.md) 附录 A。

### 当前状态（V0.1）

| 维度 | 状态 |
|---|---|
| 任务 | TASK-001～064 全部完成（详见 [`docs/TASK-PLAN.md`](docs/TASK-PLAN.md) §10） |
| 测试 | 后端 459、前端 448、E2E 31（+1 可选真实供应商），见 [`docs/reports/TEST-REPORT-0.1.0.md`](docs/reports/TEST-REPORT-0.1.0.md) |
| 平台实测 | **Windows 11**；Windows 10 为兼容目标，**未实测** |
| 签名 | 未签名（ADR-011），首次运行可能被 SmartScreen 提示 |

---

## 文档索引

> `docs/_design-baseline.md` 是**唯一事实来源**；交付文档与之冲突时以基线为准。

| 文档 | 说明 |
|---|---|
| [_design-baseline.md](docs/_design-baseline.md) | 设计基线（版本矩阵、数据模型、API、ADR-001–020） |
| [PRD.md](docs/PRD.md) | 产品需求（FR-001–FR-018、非功能需求、红线） |
| [ARCHITECTURE.md](docs/ARCHITECTURE.md) | 架构设计（模块边界、时序图、技术决策） |
| [DATABASE.md](docs/DATABASE.md) | 数据库设计（V1/V2 DDL、数据字典、Flyway 策略） |
| [ER-DIAGRAM.md](docs/ER-DIAGRAM.md) | ER 图 |
| [API.md](docs/API.md) | 本地 API 规范（26 端点、SSE 协议、错误码） |
| [AI-INTEGRATION.md](docs/AI-INTEGRATION.md) | AI 集成（多协议适配、流式归一化） |
| [ELECTRON.md](docs/ELECTRON.md) | 桌面端设计（IPC、窗口、快捷键、CSP） |
| [SECURITY.md](docs/SECURITY.md) | 安全设计（威胁模型、密钥生命周期） |
| [DEVELOPMENT.md](docs/DEVELOPMENT.md) | 开发指南（环境、脚本、规范、常见问题） |
| [CONSISTENCY-REPORT.md](docs/CONSISTENCY-REPORT.md) | 跨文档一致性核验（基线 §15 的 12 项）与审查报告复验 |
| [TEST-PLAN.md](docs/TEST-PLAN.md) | 测试计划 |
| [DEPLOYMENT.md](docs/DEPLOYMENT.md) | 部署与打包 |
| [TASK-PLAN.md](docs/TASK-PLAN.md) | 任务计划（TASK-001–TASK-064） |
| [PROJECT-STATUS.md](docs/PROJECT-STATUS.md) | 项目状态看板 |
| [README.md](docs/README.md) | 文档索引与维护约定 |

---

## 协作约定

分支模型、提交规范（Conventional Commits + `Refs: TASK-0xx`）与 PR 审查清单见 [`CONTRIBUTING.md`](CONTRIBUTING.md)。

## 许可

内部项目，未授权不得外部分发。

---

## 用户指南（V0.1）

> 安装后在**安装目录根部**可找到完整说明文件 `使用说明.txt`（随安装包提供）。
> 本节是其要点摘要，完整内容以该文件为准。

### 1. 授权前置声明（必读）

- 请在**已获得面试方/考试方明确授权**的场景下使用；
- 仅用于允许 AI 辅助的面试准备、模拟练习，以及**已结束**的笔试复盘或获授权训练场景；
- **禁止**用于进行中的受限考试、监考场景或违反所在单位/平台规则的用途；
- 是否使用、何时使用由你自行判断，并承担相应责任。

### 2. 安装（未签名，属预期）

1. 运行 `InterviewCopilot-0.1.0-x64-setup.exe`；
2. 若出现 SmartScreen「Windows 已保护你的电脑」→ 点「更多信息」→「仍要运行」；
   原因：V0.1 **未做代码签名**（ADR-011），不是文件损坏；
3. 按用户安装（无需管理员），可自定义目录；自动创建桌面与开始菜单快捷方式；
4. 校验完整性：`Get-FileHash .\InterviewCopilot-0.1.0-x64-setup.exe -Algorithm SHA256`，
   与发布方 `SHA256SUMS.txt` 比对。

### 3. 首次配置（三步）

| 步骤 | 操作 |
|---|---|
| 1 | 「供应商」→ 新增（或编辑内置）→ 选协议、填 Base URL 与 API Key |
| 2 | 「测试连通性」→「同步模型」 |
| 3 | 模型列表「设为默认」→ 回「问答」开始提问 |

> API Key 只写入 Windows 凭据管理器（不可用时降级 DPAPI 加密文件），界面仅显示末四位；
> 编辑时留空表示"不更换凭据"。部分服务商的 Base URL 需要带版本后缀（如 `/v1`）。

### 4. 使用与快捷键

| 功能 | 说明 |
|---|---|
| 问答 | Enter 发送、Shift+Enter 换行；可「停止」；回答与代码块均可复制 |
| 悬浮窗 | 默认 `Ctrl+Shift+Space` 显隐；可拖拽/缩放/调透明度/置顶 |
| 快捷发送 | 默认 `Ctrl+Shift+Enter`，聚焦悬浮窗输入（**不自动发送**） |
| 历史 | 自动保存，支持搜索/置顶/归档/改名/删除/清空 |
| 主题 | 跟随系统 / 浅色 / 深色，即时生效并记住 |

### 5. 数据与隐私

- 数据目录：`%APPDATA%\InterviewCopilot`（`data\interview-copilot.db`、`logs\`、`window-state.json`）；
- 日志**默认不记录**提示词与回答内容（可在设置中显式开启，有隐私风险）；
- 卸载**默认保留**数据目录；彻底清理需手动删除；
- 会话与设置仅存本机，不上传自建服务器。

### 6. 常见问题

| 现象 | 处理 |
|---|---|
| 「本地服务启动失败」 | 查看 `logs\server.log`；错误横幅可点「查看日志」；常见原因为端口占用/磁盘不足 |
| 端口占用 | 默认 18765，被占用自动尝试 18766–18774；`netstat -ano | findstr 18765` 定位 |
| 连通性测试失败 | 核对 Base URL、模型名、Key 额度；401=Key 无效，429=限流/配额 |
| 快捷键无效 | 可能被其他软件占用；到「设置 → 快捷键」重新录制（需含 Ctrl/Alt/Shift） |
| 悬浮窗找不到 | 按 `Ctrl+Shift+Space` 或托盘菜单；越界会自动回到可见区域 |