# 测试报告 — V0.1（Sprint 0 第一批：TASK-001～TASK-004）

| 项目 | 内容 |
|---|---|
| 报告 ID | TEST-REPORT-V0.1（批次 1） |
| 版本 | 0.1.0 |
| 执行日期 | 2026-12-01 |
| 执行环境 | Windows 11 专业版 Build 26300 x64；PowerShell 5.1.26100.10068；Node v24.18.0；npm 11.16.0；Temurin JDK 21.0.12.1；Git 2.53.0.windows.3 |
| 执行人 | Lead |
| 覆盖任务 | TASK-001、TASK-002、TASK-003、TASK-004 |
| 结论 | **通过**（4/4 任务 DONE；无 FAIL；遗留 1 项与本批无关的依赖缺口，见 §6） |

> 说明：本报告只记录**实际执行**的命令与结果。未执行的项标注 `NOT RUN` 并说明原因，不得视为通过。

---

## 1. 测试环境

| 项 | 值 |
|---|---|
| 仓库根 | `C:\Users\Lenovo\Desktop\ms` |
| 分支 | `main` |
| 基线提交 | `4801240 chore(repo): initialize monorepo skeleton` |
| 数据目录 | 本批未涉及（无运行时） |
| 网络 | registry.npmjs.org、repo.maven.apache.org 均可达（HTTP 200） |

---

## 2. 执行结果汇总

| # | 用例 | 命令 / 方法 | 预期 | 实际 | 结论 |
|---|---|---|---|---|---|
| 1 | IT-REPO-001 仓库初始化 | `git rev-parse --is-inside-work-tree`；`git symbolic-ref --short HEAD` | `true` / `main` | `true` / `main` | PASS |
| 2 | UT-REPO-001 目录结构 | 目录创建脚本 + 递归列举 | 与基线 §3 一致 | 20 个目录创建，`apps/desktop`、`apps/server`、`packages/shared`、`scripts` 齐全 | PASS |
| 3 | UT-REPO-002 `.gitignore` 生效 | `git check-ignore -v <12 类路径>` | 12/12 命中 | 12/12 命中（见 §3） | PASS |
| 4 | 提交规范 | `git log --oneline` | `type(scope): subject` + `Refs:` | `chore(repo): initialize monorepo skeleton`（footer 含 `Refs: TASK-001..004`） | PASS |
| 5 | UT-REPO-003 规范文件存在性 | 文件系统检查 | CONTRIBUTING/PR 模板/ISSUE 模板/docs README 齐全 | 齐全（含 `.github/pull_request_template.md`、`.github/ISSUE_TEMPLATE/task.md`） | PASS |
| 6 | UT-REPO-004 提交信息正则 | 正则校验样例 | 合法通过、非法拒绝 | 合法样例 `chore(repo): initialize monorepo skeleton` 通过；`Update readme`/`feat: add health`/缺 `Refs` 均不合规 | PASS |
| 7 | UT-ROOT-001 根 package.json 字段 | 读取 JSON | workspaces/engines/version 正确 | `workspaces:["apps/*","packages/*"]`、`engines:{node:">=24.18.0 <25",npm:">=11.0.0"}`、`version:0.1.0` | PASS |
| 8 | UT-ROOT-002 脚本键集合 | 与基线 §11 比对 | 11 个键名逐字一致 | 11 个键名全部一致（另有 `typecheck`/`format` 为设计补充） | PASS |
| 9 | IT-ROOT-001 干净环境安装 | 删除 `node_modules` 后 `npm ci` | 成功、无 gyp/EBADENGINE | 成功，`added 700 packages in 13s`，exit 0，无 gyp 输出 | PASS |
| 10 | 依赖完整性 | `npm ls --depth=0` | 无 missing/invalid | 无 missing/invalid；两个 workspace 均已链接 | PASS |
| 11 | lockfile 版本 | 读取 `package-lock.json` | lockfileVersion 3 | `"lockfileVersion": 3` | PASS |
| 12 | 静态检查 | `npm run lint` | exit 0 | exit 0（ESLint 9.39.5，flat config `eslint.config.mjs` 正常加载） | PASS |
| 13 | 格式检查 | `npm run format` | exit 0 | exit 0（`All matched files use Prettier code style!`） | PASS |
| 14 | UT-ENV-001 环境自检全通过 | `npm run check:env` | 无 FAIL、退出码 0 | `16 PASS / 3 WARN / 0 FAIL / 1 INFO`，退出码 0 | PASS |
| 15 | UT-ENV-001b JSON 输出 | `check-env.ps1 -Json` → `ConvertFrom-Json` | 合法纯 JSON | 解析成功，`ok=true, pass=16, warn=3, fail=0, results=20` | PASS |
| 16 | UT-ENV-002 缺失项场景 | 破坏 `JAVA_HOME` + 移除 PATH 中 JDK | 对应项 FAIL、退出码 1 | `[FAIL] JAVA_HOME`、`[FAIL] Java 版本`，`2 FAIL`，退出码 1 | PASS |
| 17 | 脚本只读性 | 执行前后 `git status` | 无变化 | 无变化（工作区干净） | PASS |
| 18 | 脚本耗时 | 计时单次执行 | ≤60 s | 2.6 s | PASS |
| 19 | PS 5.1 兼容 | 解析器 + 实际执行 | 无语法错误 | `Parser::ParseFile` 无错误；PowerShell 5.1 直接执行成功 | PASS |

---

## 3. `.gitignore` 命中明细（`git check-ignore -v`）

| 路径 | 命中规则 |
|---|---|
| `node_modules\eslint\package.json` | `.gitignore:2:node_modules/` |
| `dist\app.exe` | `.gitignore:3:dist/` |
| `apps\desktop\out\main\index.js` | `.gitignore:5:out/` |
| `apps\server\target\app.jar` | `.gitignore:6:target/` |
| `build\jre\bin\java.exe` | `.gitignore:4:build/` |
| `logs\main.log` | `.gitignore:11:logs/` |
| `data\interview-copilot.db` | `.gitignore:16:*.db` |
| `data\interview-copilot.db-wal` | `.gitignore:17:*.db-wal` |
| `.env` | `.gitignore:23:.env` |
| `.env.local` | `.gitignore:42:*.local` |
| `coverage\lcov.info` | `.gitignore:32:coverage/` |
| `test-results\result.json` | `.gitignore:33:test-results/` |

**安全断言**：提交前审计暂存区 47 个文件，`node_modules`、`*.db`、`*.log`、`dist/`、`out/`、`target/`、`build/`、真实 `.env` **均未被跟踪**；`docs/` 下 22 个文件全部为新增（`A`），**无删除或覆盖**。

---

## 4. 环境自检输出摘要

```text
[PASS] Windows 版本 — Microsoft Windows 11 专业版（Build 26300，64 位）
[PASS] PowerShell — 5.1.26100.10068（Desktop）
[WARN] 执行策略 — CurrentUser = Undefined（npm.ps1 无法直接执行）
[PASS] Node.js — v24.18.0
[PASS] npm — v11.16.0
[PASS] JAVA_HOME — C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\
[PASS] Java 版本 — openjdk version "21.0.12.1" ... Temurin-21.0.12.1+1
[PASS] javac — javac 21.0.12.1
[PASS] Git — git version 2.53.0.windows.3
[WARN] Maven Wrapper — mvnw.cmd 尚未生成（TASK-005 交付），但系统 Maven 可用
[PASS] 磁盘空间 — C: 剩余 40.3 GB
[PASS] registry.npmjs.org — 可达（HTTP 200）
[PASS] repo.maven.apache.org — 可达（HTTP 200）
[INFO] pnpm — 未安装（预期，本项目使用 npm workspaces，ADR-001）
[WARN] VS Build Tools — 未安装（预期；本项目禁止引入需本地编译的 Node 原生模块）
[PASS] 项目目录 — C:\Users\Lenovo\Desktop\ms
[PASS] npm workspaces — [apps/*, packages/*]
[PASS] 关键配置文件 — 齐全（8 项）
[PASS] 依赖安装状态 — node_modules 与 package-lock.json 均存在
[PASS] Git 仓库 — 已初始化

汇总：16 PASS / 3 WARN / 0 FAIL / 1 INFO
```

**3 项 WARN 均为预期**（执行策略属本机安全设置、Maven Wrapper 待 TASK-005、VS Build Tools 按 ADR-006 明确不需要）。

---

## 5. 未执行项（NOT RUN）与原因

| 用例 | 状态 | 原因 |
|---|---|---|
| `npm run typecheck` | NOT RUN | 尚无 `tsconfig.json` 与任何 TS 源码（TASK-009 建立 electron-vite + tsconfig 后启用）；当前为显式未实现占位（退出码 1） |
| `npm run test:desktop` | NOT RUN | 无前端测试框架配置与用例（TASK-040） |
| `npm run test:server` | NOT RUN | 后端 Maven 工程尚未创建（TASK-005） |
| `npm run build` / `build:server` / `build:jre` / `build:installer` / `dev` / `verify` | NOT RUN | 均为显式未实现占位，按基线 §11 待对应任务替换为真实命令 |
| Electron E2E | NOT RUN | Electron 主进程尚未实现（TASK-009）；且本机 Electron 二进制未就绪（见 §6） |

> 全部占位脚本均已验证为"打印 `TASK-0xx: not implemented` 并退出码 1"，**不存在"空跑即通过"**。

---

## 6. 遗留问题与风险

| # | 问题 | 影响 | 处置 |
|---|---|---|---|
| R-01 | 本机 `node_modules/electron/dist/electron.exe` 缺失：npm 11.16 的 `allowScripts` 阻止了 postinstall，且二进制下载极慢（1 小时未完成，缓存为 v44.7.0） | 阻断 TASK-009（Electron 主窗口） | 归入 TASK-009 前置：执行 `npm approve-scripts electron` 或设置镜像 `ELECTRON_MIRROR` 后重新安装，并在 DEVELOPMENT.md 记录 |
| R-02 | `electron-winstaller@5.4.0` 的 install script 未被 allowScripts 覆盖（npm 警告） | 不影响 V0.1 NSIS 打包（非必需模块） | 若 TASK-012 打包受阻，再评估 `npm approve-scripts electron-winstaller` |
| R-03 | PowerShell 执行策略为 `Undefined`（Restricted） | `npm run` 经 `npm.ps1` 无法执行 | 已统一改用 `npm.cmd`；脚本内部不修改系统策略 |
| R-04 | `npm ls` 显示 eslint 9.39.5 已标记 deprecated | 无功能影响 | 基线 ADR-016 已锁定该版本（兼容 typescript-eslint 8.x）；升级需整体验证，列入技术债 |
| R-05 | `dist/` 未创建 `.gitkeep`（按 TASK-001 要求） | 无 | 由构建脚本按需创建 |

---

## 7. 结论

- TASK-001～TASK-004 的验收标准均**由实际执行结果支撑**，无虚构。
- 工程初始化达成：Monorepo 骨架、工程规范、npm workspaces + 锁文件、只读环境自检脚本。
- 下一步：TASK-005（Spring Boot 骨架 + `/health`）→ TASK-009（Electron 骨架）→ TASK-011（托管 Java 进程）。
