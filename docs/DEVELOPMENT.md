# Interview Copilot 开发手册（DEVELOPMENT）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


> **版本**：v0.1.0
> **日期**：2026-11-30
> **状态**：评审中（TASK-001 起可执行）
> **维护人**：技术负责人（Lead）
> **读者**：参与 Interview Copilot V0.1 开发的前端、后端、Electron 与测试工程师，以及新加入项目的成员
> **事实来源**：`docs/_design-baseline.md`（内部单一事实来源，下称"基线"）。本文与基线冲突时以基线为准。本文只回答"本机怎么装、怎么跑、怎么写、怎么查"，产品范围见 PRD.md，架构与模块边界见 ARCHITECTURE.md，数据库见 DATABASE.md，接口见 API.md，Electron 进程细节见 ELECTRON.md，安全细则见 SECURITY.md，测试策略见 TEST-PLAN.md，任务与排期见 TASK-PLAN.md，打包与发布见 DEPLOYMENT.md。
> **记号**：`> 设计补充：` 表示基线未逐字规定、本文为实现与操作需要给出的设计建议；其最终形态以对应 TASK 的实现与评审结论为准。本文**不**声称任何命令、测试或构建已经在目标仓库上执行过。
>
> **当前仓库状态**：基线 §1 记录当时 `C:\Users\Lenovo\Desktop\ms` 为空目录；截至本文撰写，仓库仅有 `docs/` 下的交付文档（其余文档由并行任务产出），仍无 Git 仓库与任何代码。`git init` 在 TASK-001 执行。因此 §2 的部分命令（`npm install`、`npm run dev` 等）在 TASK-001～TASK-003 落地前会因缺少 `package.json` / `pom.xml` 而失败，这是预期状态，不是环境故障；不能据此推断仓库已具备可运行骨架。

---

## 1. 环境要求

### 1.1 实测环境（基线 §1，2026-11-30 本机）

| 项目 | 实测结果 | 对开发者的结论 |
|---|---|---|
| 操作系统 | Windows 11 专业版 10.0.26300，64 位 | 满足；V0.1 只支持 Windows x64，不做 macOS/Linux |
| PowerShell | 5.1.26100 | 满足；`scripts/` 下脚本使用 pwsh/cmd 兼容语法 |
| JDK | Temurin 21.0.12.1 LTS，`JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\` | 满足；必须使用 21 LTS 全量 JDK（含 jmods） |
| Maven | 3.10.0（`C:\Users\Lenovo\.workbuddy-ai\binaries\maven\apache-maven-3.10.0`） | 满足；仓库提交 Maven Wrapper（`apps/server/mvnw`） |
| Node.js | v24.18.0 | 满足（Vite 8 要求 ≥22.12） |
| npm | 11.16.0 | 满足；npm workspaces 管理 Monorepo |
| pnpm | **未安装** | 不使用 pnpm（ADR-001），改用 npm workspaces |
| Git | 2.53.0.windows.3，user 已配置 | 满足；提交前必须已配置 `user.name` / `user.email` |
| VS Build Tools / Windows SDK | **未安装**（无 cl.exe） | 禁止引入需本地编译的 Node 原生模块；JNA 自带 win32 原生库可用；不做代码签名 |
| 磁盘 | C: 剩余 43 GB；D: 剩余 198 GB | 满足；Electron + JRE + 安装包构建预计占用 3–5 GB |
| 网络 | 可访问 registry.npmjs.org 与 repo.maven.apache.org | 满足；可安装依赖（另需下载 Electron/NSIS 二进制，见 §9.6） |

> 上表是基线记录的本机实测结果，本文**不**重新宣称对当前机器的验证结论。换机器或重装系统后，统一执行 §11 的 `npm run check:env` 重新自检。

### 1.2 版本矩阵（锁版，禁止擅自升降级）

#### 1.2.1 桌面端 / 前端（npm，`apps/desktop`，全部精确版本，提交 `package-lock.json`）

| 包 | 版本 | 包 | 版本 |
|---|---|---|---|
| electron | 45.5.0 | electron-builder | 26.18.0 |
| electron-vite | 6.0.0 | vite | 8.4.0 |
| @vitejs/plugin-vue | 6.0.11 | vue | 3.5.46 |
| vue-router | 5.5.3 | pinia | 4.1.0 |
| element-plus | 2.14.9 | @element-plus/icons-vue | 2.3.2 |
| tailwindcss | 3.4.19 | postcss | 8.5.34 |
| autoprefixer | 10.7.1 | typescript | 5.9.3 |
| vue-tsc | 3.3.14 | markdown-it | 15.0.3 |
| highlight.js | 11.12.0 | dompurify | 3.5.0 |
| electron-log | 5.4.4 | concurrently | 10.0.7 |
| wait-on | 9.5.1 | cross-env | 10.1.0 |
| vitest | 5.1.2 | @vue/test-utils | 2.6.0 |
| jsdom | 31.0.1 | @playwright/test | 1.65.1 |
| eslint | 9.39.5 | typescript-eslint | 8.74.0 |
| eslint-plugin-vue | 10.12.1 | vue-eslint-parser | 10.4.2 |
| prettier | 3.10.1 | @types/node | 24.19.4 |
| globals | 17.14.0 | @swc/core | optional peer，V0.1 不安装 |

锁版要点：

- **TypeScript 锁 5.9.3**，不升级 7.x：typescript-eslint 8.74.0 要求 `typescript <6.1.0`（ADR-002）。
- **Tailwind CSS 锁 3.4.19**，不升级 v4：避免与 Element Plus 的 preflight/层叠冲突（ADR-003）。
- **ESLint 锁 9.39.5**（ADR-016），是兼容 typescript-eslint 与 eslint-plugin-vue 的成熟组合。
- `vue-router` 5.5.3 要求 `vue ^3.5.34`，已由 vue 3.5.46 满足。
- `@types/markdown-it` 等纯类型包在 TASK-009 按 markdown-it 15 的匹配版本锁定并记录，不提前猜版本。
- 任何版本变更必须新增 ADR、在基线 §14 登记，并同步 ARCHITECTURE / DEPLOYMENT / TEST-PLAN 与本文。

#### 1.2.2 后端（Maven，`apps/server`，父版本由 Spring Boot BOM 托管）

| 依赖 | 版本 | 说明 |
|---|---|---|
| Java | 21（Temurin 21.0.12.1） | `maven.compiler.release=21`；`spring.threads.virtual.enabled=true` |
| spring-boot-starter-parent | 3.5.16 | 固定 3.x 最新补丁 |
| spring-boot-starter-web / validation / test | 3.5.16 | |
| mybatis-spring-boot-starter | 3.0.5 | 面向 Boot 3.x；4.x 面向 Boot 4，不可用（ADR-005） |
| sqlite-jdbc | 3.49.1.0 | Boot 3.5.16 托管版本，不覆盖 |
| flyway-core | 11.7.2 | Boot 托管；内含 SQLite 支持类，无需额外模块（ADR-004） |
| jna / jna-platform | 5.19.1 | Windows Credential Manager / DPAPI（ADR-006） |
| jackson | 2.21.4 | Boot 托管 |
| junit-jupiter | 5.12.2 | Boot 托管 |
| mockito | 5.17.0 | Boot 托管 |
| jacoco-maven-plugin | 0.8.16 | 覆盖率采集 |
| springdoc | 不引入 | 接口文档以 API.md 为准；不做运行时 Swagger UI |

测试中模拟 AI 供应商使用 **JDK 自带 `com.sun.net.httpserver.HttpServer`**，不引入 mockwebserver（避免 Kotlin 依赖）。

#### 1.2.3 构建工具链

Maven 3.10.0 + Maven Wrapper 3.10.0；Node 24.18.0 / npm 11.16.0；Git 2.53.0。Electron Builder 通过 NSIS/二进制下载完成打包，**不签名**（ADR-011）。V0.1 不引入 Docker、Kubernetes、Redis、消息队列或云服务。

### 1.3 环境硬约束（违反即拒绝合并）

1. **不使用 pnpm**。不要 `npm install -g pnpm`，不要启用 corepack，不要提交 `pnpm-lock.yaml`。本机 pnpm 未安装，Monorepo 使用 npm workspaces（ADR-001）。
2. **无 VS Build Tools / Windows SDK**（无 cl.exe）。禁止新增需要 node-gyp / node-pre-gyp 本地编译的依赖（如 `better-sqlite3`、`node-pty`、`keytar` 等）。若某个依赖在 `npm install` 时出现编译步骤，视为选型错误，更换依赖而不是装编译工具链。需要原生能力时放到 Java 侧（JNA 自带 win32 原生库）。
3. **必须使用完整 JDK 21（Temurin），不是 JRE**：`jlink` 需要 `$JAVA_HOME\jmods`；`build:jre` 依赖它（ADR-010）。
4. **不安装 `@swc/core`**：它是 electron-vite 的 optional peer，V0.1 不安装，避免引入额外二进制。
5. **不配置代码签名**：V0.1 安装包未签名，SmartScreen 提示属预期（ADR-011）；不得引入证书/签名脚本。
6. **不新增基础设施**：V0.1 是单机桌面应用，数据库只有 SQLite，不做账号体系、云同步、自动更新。
7. **PowerShell 执行策略可用**：Windows 客户端默认 `Restricted`，PS 5.1 会拦截 `npm.ps1`（报 `running scripts is disabled`）。首次搭建先按 §2 步骤 0 设置 `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`；无法修改策略的受限环境，所有 npm 命令统一写 `npm.cmd run ...` / `npm.cmd install`。`check:env` 的 E16 会检查该项（§11）。

### 1.4 磁盘与网络要求

- **磁盘**：基线实测 C: 剩余 43 GB、D: 剩余 198 GB；构建（Electron 运行时 + 裁剪后的 JRE + NSIS 安装包）预计占用 3–5 GB。另需 `node_modules`、Maven `~/.m2` 仓库、Electron/NSIS 下载缓存空间。仓库所在盘建议保留 ≥10 GB 可用空间（设计补充阈值，`check:env` 中为 WARN 级）。
- **网络**：需要访问 `registry.npmjs.org`（npm 依赖）与 `repo.maven.apache.org`（Maven 依赖）；首次构建还需下载 Electron 二进制、electron-builder 的 NSIS/winCodeSign 二进制、Maven Wrapper 分发包。公司代理/加速方案只允许改**下载源**，不得改版本号或忽略 integrity 校验（见 §9.6）。

### 1.5 路径与数据目录约定

- **仓库根**：`C:\Users\Lenovo\Desktop\ms`（目标 Monorepo 结构见 §3）。仓库路径不得含中文与空格；本机当前路径满足。
- **生产数据目录**：`%APPDATA%\InterviewCopilot`（主进程显式 `app.setPath('userData', …)`）；**开发数据目录**：`%APPDATA%\InterviewCopilot-dev`。
- 数据目录结构：`data/interview-copilot.db`、`logs/main.log`、`logs/server.log`、`window-state.json`；仅当 CredMan 写入失败、用户**明确确认**降级后，才存在 DPAPI 降级文件 `secrets/<providerCode>.bin`，并持续展示"降级存储"状态（ADR-019；默认不保存并提示失败）。
- **主进程 → Java 环境变量**（基线 §4，逐字遵守）：`ICP_DATA_DIR`（必填，数据目录）、`ICP_PORT`（必填，选定的本地端口）、`ICP_LOCAL_TOKEN`（必填，32B 随机令牌）、`ICP_LOG_DIR`（可选，日志目录）、`ICP_ENV`（`prod` 或 `dev`）。另 `ICP_JAVA_BIN` 仅用于测试/调试时覆盖 java 路径，不进入生产。渲染进程经 preload 获取端点，不直接读环境变量。
- `JAVA_HOME` 固定含空格（`C:\Program Files\Eclipse Adoptium\...`），所有脚本与命令行必须加引号。

### 1.6 自检入口

完成环境安装后，统一用 `npm run check:env` 自检（检查项见 §11）。该脚本在 TASK-004 落地前不存在，属预期。

---

## 2. 首次搭建（命令级）

> 本节假设你已安装：Git 2.53+、Node 24.18.0、npm 11.16.0、Temurin JDK 21（设置 `JAVA_HOME`）。Maven 用仓库自带 Wrapper 或本机 3.10.0（见 §2.3）。仓库当前仅有文档，`npm install` / `npm run dev` 需等 TASK-001～TASK-012 依次落地后才能全部成功。

### 2.0 步骤 0：PowerShell 执行策略（一次性前置）

```powershell
Get-ExecutionPolicy -Scope CurrentUser   # 预期 RemoteSigned（或 Unrestricted/Bypass）
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned
```

Windows 客户端默认 `Restricted`，PS 5.1 下 `npm` 会被 `npm.ps1` 的脚本策略拦截（`running scripts is disabled`）；`RemoteSigned` 只影响当前用户、无需管理员，且允许本地脚本执行。受限环境无法修改策略时，本文所有 `npm` 命令改用 `npm.cmd`（如 `npm.cmd run dev`、`npm.cmd install`）。该项由 `check-env.ps1` 的 E16 检查（§11）。

### 2.1 步骤 1：获取代码

**场景 A：本机从无 Git 仓库的初始状态开始**

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
git init
git branch -M main
# 若本机尚未配置过 Git 身份
git config user.name  "你的名字"
git config user.email "you@example.com"
```

随后 TASK-001 创建 Monorepo 目录骨架与 `.gitignore` / `.editorconfig` / `README.md`，TASK-003 提交根 `package.json` 与 `package-lock.json`。首次提交前确认 `git status` 中不含 `node_modules/`、`dist/`、`build/`、`out/`、`target/`、`*.log`。

**场景 B：从远端克隆**

```powershell
git clone <repository-url> C:\Users\Lenovo\Desktop\ms
Set-Location C:\Users\Lenovo\Desktop\ms
```

**预期**：目录中出现 `apps/`、`packages/`、`scripts/`、`docs/`、`package.json` 等。**失败排查**：目标目录非空时 `git clone` 会失败（当前 `docs/` 已有文档）——克隆请选空目录或先备份；网络/证书问题见 §9.6。不要用「下载 ZIP」替代 Git，后续提交与审查都会受影响。

### 2.2 步骤 2：安装依赖（根目录，一次装齐）

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
node -v      # 预期 v24.18.0
npm -v       # 预期 11.16.0
npm install
```

- 根 `package.json` 为私有包，声明 `workspaces: ["apps/*", "packages/*"]`；在**根目录**执行一次 `npm install`，即安装 `apps/desktop`、`packages/shared` 的全部 Node 依赖（`apps/server` 的依赖由 Maven 管理，不参与 npm 安装），并在根 `node_modules` 中建立 workspace 链接。
- 提交并保留 `package-lock.json`；CI 用 `npm ci` 保证可重现；**禁止**删除 lock 文件、手工修改 lock、混用 pnpm/yarn。
- **预期输出**：常规的 `added N packages` 汇总；根 `node_modules` 生成；`node_modules/@interview-copilot/desktop` 与 `.../shared` 为指向 workspace 的链接；**不应出现 node-gyp 编译日志**。
- **验证**：`npm ls --depth=0` 不报 missing/invalid；`npm run check:env`（TASK-004 后）。
- **失败排查**：`ENOENT: package.json` → 骨架尚未落地（预期，等 TASK-003）；`EBADENGINE` → Node 版本不符（§9.1）；注册表 403/timeout → §9.6；出现 gyp/编译 → 违反 §1.3，立即停止并更换依赖；`EPERM` 文件被占用 → 关闭占用进程（杀毒/编辑器）后重试。

### 2.3 步骤 3：Maven Wrapper 说明

`apps/server/` 提交 `mvnw`、`mvnw.cmd` 与 `.mvn/wrapper/maven-wrapper.properties`（Wrapper 3.10.0）。开发者不需要全局 Maven；首次运行 Wrapper 会按 `maven-wrapper.properties` 下载 Maven 3.10.0 分发包到本地缓存。

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms\apps\server
.\mvnw.cmd -v
```

**预期**：输出 Maven 版本 3.10.0、Java version 21.0.12.1、Maven home 指向 Wrapper 缓存目录。**失败排查**：`JAVA_HOME` 无效/指向 JRE → §9.2；下载慢 → 配置 `settings.xml` 镜像或临时用本机 Maven 3.10.0（不改变构建命令语义）；`mvnw` 行尾/权限问题 → Windows 统一用 `mvnw.cmd`。

> 构建命令写法统一如下（避免 `mvn` / Wrapper 混用）：根脚本内部调用 `build:server`，其 Maven 命令以基线 §11 为准；手工验证时在仓库根二选一执行：`mvn.cmd -f apps/server/pom.xml -DskipTests package`（本机 PATH 含 Maven 3.10.0，实测满足），或 `apps\server\mvnw.cmd -f apps/server/pom.xml -DskipTests package`（无全局 Maven 时；也可进入 `apps/server` 后执行 `.\mvnw.cmd package`）。**不要**在仓库根执行裸 `mvn -DskipTests package`——根目录没有 `pom.xml`，必然失败。根脚本的最终命令形式由 TASK-003/TASK-012 定稿（设计补充），但组合语义不得偏离本节与基线 ADR-020。

### 2.4 步骤 4：环境自检

```powershell
npm run check:env
```

**预期**：逐项输出 `[PASS] E01 ...`，末尾汇总 `0 FAIL`，退出码 0；可接受少量 `[WARN]`（如端口 18765 被占用）。出现 `[FAIL]` 必须先修复再继续，详见 §11。

### 2.5 步骤 5：开发模式启动

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
npm run dev
```

**行为（基线 §4）**：`npm run dev` = 先构建后端 jar（等价于在仓库根执行 `mvn.cmd -f apps/server/pom.xml -DskipTests package`，见 §2.3），再执行 `electron-vite dev`；主进程在 dev 下同样 spawn 系统 `java` + 本地 jar，**与生产同一 spawn 代码路径**，只替换 java 路径与 jar 位置，因此 dev 能真实验证托管 Java 链路。

**预期顺序**：

1. Maven `BUILD SUCCESS`，产出 `apps/server/target/interview-copilot-server-0.1.0.jar`；
2. `electron-vite dev` 构建 main/preload，启动 renderer Vite dev server（`http://localhost:5173`）；
3. Electron 窗口出现：启动期显示本地启动画面 → 主进程选端口、生成 32B 令牌、spawn Java → 轮询 `GET /api/v1/health`（每 250 ms，超时 45 s）→ 就绪后主窗口（1280×820，最小 1024×680）显示；
4. 生成开发数据目录 `%APPDATA%\InterviewCopilot-dev`（`data/interview-copilot.db`、`logs/main.log`、`logs/server.log`、`window-state.json`）。

**验证**：在另一个终端执行 `curl.exe -s http://127.0.0.1:18765/api/v1/health`（health 公开、无需令牌）。默认端口 18765，被占用时主进程依次尝试 18766–18774，**实际端口**以 `window.icp.backend.getEndpoint()` 返回的 `apiBase` 或 `main.log` 为准，不要写死。**失败排查**：jar 未生成 → 看 Maven 报错；进程报 Java 找不到 → §9.2；10 个端口全被占 → §9.3；Electron 二进制下载失败 → §9.6；窗口空白 → 打开 DevTools 看 renderer 错误；`DB_MIGRATION_FAILED` → 迁移失败应用拒绝启动，见 §5.4。

注意：dev 下修改 renderer 走 HMR；修改 main/preload 需等 electron-vite 自动重启；不要同时开两个 `npm run dev`（单实例锁 + 端口竞争）。

### 2.6 步骤 6：生产构建与安装包

```powershell
npm run build              # 仅 electron-vite 三端构建（不含 jar/JRE/安装包）
npm run build:installer    # 一次成包：build:server → build:jre → build → electron-builder
```

- `npm run build`：**仅**执行 electron-vite 三端构建（main/preload/renderer），产物在 `apps/desktop/out/**`（`out/main`、`out/preload`、`out/renderer`），供 electron-builder 的 `files: out/**` 使用；不构建 server jar/JRE、不生成安装包（ADR-020）。
- `npm run build:server`：`mvn.cmd -f apps/server/pom.xml -DskipTests package` → `apps/server/target/interview-copilot-server-0.1.0.jar`（命令写法见 §2.3）。
- `npm run build:jre`：`scripts/build-jre.ps1` 用 `jlink` 从 Temurin 21 的 jmods 构建最小运行时到 `build/jre`（模块列表与参数见 §9.8）。
- `npm run build:installer`：按 ADR-020 **一次成包**：先清理 `apps/server/target/`、`build/`、`dist/`、`apps/desktop/out/`，再依次执行 `build:server` → `build:jre` → `build` → electron-builder；输出 `dist/InterviewCopilot-0.1.0-x64-setup.exe`。`extraResources` 映射 `server/app.jar` 与 `runtime/**`；`asar:true`；NSIS 非一键安装、`perMachine=false`、允许改安装目录、桌面+开始菜单快捷方式、`deleteAppDataOnUninstall=false`。安装包**未签名**（ADR-011），SmartScreen 提示属预期。

单独需要前端产物用 `npm run build`，需要 server jar 用 `npm run build:server`；完整发布只用 `npm run build:installer`，不要手工拼步骤，也不要重复跑 `build`（ADR-020 已在内部包含）。

- **发布前版本三处一致**：根 `package.json`、`apps/desktop/package.json`、`apps/server/pom.xml` 均为 `0.1.0`。

**失败排查**：`jlink` 报错 → §9.8；`winCodeSign` 符号链接失败 → §9.7；二进制下载超时 → §9.6；版本不一致导致产物版本错误或构建失败 → 对齐三处版本；磁盘不足 → §1.4。**注意**：构建不启动应用、不占用 18765；但若上一步 dev 未退出，先关闭 Electron 与残留 Java 再打包，避免文件占用。

> 设计补充：V0.1 的"生产预览"以安装包 + `scripts/smoke.ps1` 冒烟为主（TASK-013）；如仅需快速看 renderer 生产构建效果，可在 TASK-012 确认后使用 electron-vite 的 preview 能力，不把它作为验收依据。

### 2.7 首次搭建验收点

- [ ] `git status` 干净、默认分支为 `main`、`.gitignore` 已排除构建产物与日志；
- [ ] `node -v` = v24.18.0、`npm -v` = 11.16.0、`java -version` = 21.0.12.1；
- [ ] 根目录 `npm install` 成功且**无** node-gyp 编译；
- [ ] `npm run check:env` 0 FAIL；
- [ ] `Get-ExecutionPolicy -Scope CurrentUser` 为 `RemoteSigned`（或已统一使用 `npm.cmd`），`check:env` E16 通过；
- [ ] `npm run dev` 能出现主窗口，`/api/v1/health` 返回 `status: UP`，开发数据目录已生成；
- [ ] 关闭应用后无残留 `java.exe`/`electron.exe` 进程（任务管理器核对）。

---

## 3. 仓库结构

### 3.1 目录树（基线 §3，目标结构）

```text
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

> 设计补充（不改变基线结构）：`apps/server/src/main/resources/` 下按基线 §3.1/§6.3 组织 `application.yml`、`db/migration/V*.sql`、`mapper/<module>/*.xml`，由 TASK-005/TASK-007 落地；`build/`（jlink 的 `build/jre` 等中间产物）与 `dist/`（安装包输出）均被 gitignore。

### 3.2 关键文件作用表

| 路径 | 作用 | 落地任务 |
|---|---|---|
| `package.json` | 私有根包：`workspaces`、根 scripts、engines | TASK-003 |
| `package-lock.json` | 全仓依赖锁定（提交，CI 用 `npm ci`） | TASK-003 |
| `.nvmrc` | Node 版本 24.18.0 | TASK-003 |
| `.gitignore` / `.editorconfig` / `.prettierrc` / `eslint.config.js` | 忽略规则、编辑器与代码风格、ESLint 9 flat config | TASK-001/002 |
| `README.md` | 项目简介与快速启动 | TASK-001 |
| `CHANGELOG.md` | Keep a Changelog 版本记录 | Sprint 4 |
| `apps/desktop/electron/main/index.ts` | 主进程入口：单实例锁、生命周期、窗口、退出编排 | TASK-009/011 |
| `apps/desktop/electron/main/backend/java-process.ts` | spawn `java.exe -jar` 并注入 `ICP_*` 环境变量 | TASK-011 |
| `.../backend/port-picker.ts` | 18765 起（18766–18774 回退）选端口 | TASK-011 |
| `.../backend/token.ts` | `crypto.randomBytes(32).toString('hex')` 令牌 | TASK-011 |
| `.../backend/health.ts` | `/api/v1/health` 轮询（250 ms / 超时 45 s） | TASK-011 |
| `.../ipc/{app,backend,window,shortcut,clipboard}.ts` | 各域 IPC handler，返回统一结构 | TASK-009/011 |
| `.../main/windows/{main-window,floating-window,tray}.ts` | 主窗口/悬浮窗/托盘 | TASK-009/043+ |
| `.../main/security/{csp,navigation}.ts` | CSP 注入、导航与 window.open 拦截 | TASK-009 |
| `.../main/store/window-state.ts` | 窗口几何持久化 `window-state.json` | TASK-009 |
| `.../preload/index.ts` | `contextBridge` 暴露 `window.icp` 白名单 | TASK-009 |
| `electron.vite.config.ts` | main/preload/renderer 三端构建配置 | TASK-009 |
| `tailwind.config.ts` / `postcss.config.cjs` | Tailwind 3.4（`preflight:false`）/ PostCSS | TASK-010 |
| `electron-builder.yml` | NSIS 打包配置 | TASK-012 |
| `src/services/http.ts` | 统一 fetch：注入 `apiBase` 与 `X-ICP-Token`、错误归一 | TASK-011/029+ |
| `src/services/sse-parser.ts` | fetch + ReadableStream 的 SSE 解析（ADR-007） | TASK-029+ |
| `src/services/{chat,provider,settings}-api.ts` | 按域封装 API 调用 | Sprint 1/2 |
| `src/composables/useSseChat.ts` | 流式问答状态机（批量 flush、取消） | TASK-029+ |
| `src/composables/useMarkdown.ts` | markdown-it → DOMPurify → 高亮 | TASK-030+ |
| `src/stores/{session,provider,settings,ui}.ts` | Pinia 业务状态 | Sprint 1/2 |
| `apps/server/pom.xml` | 后端依赖与构建（Boot 3.5.16） | TASK-005 |
| `apps/server/mvnw(.cmd)` / `.mvn/wrapper/maven-wrapper.properties` | Maven Wrapper 3.10.0 | TASK-005 |
| `apps/server/src/main/resources/application.yml` | 端口 127.0.0.1、SQLite 连接串、Flyway、日志 | TASK-005/007 |
| `apps/server/src/main/resources/db/migration/V1__init_schema.sql` | 7 张业务表 + 索引 | TASK-007 |
| `apps/server/src/main/resources/db/migration/V2__seed_providers_and_prompts.sql` | 内置供应商/提示词/默认设置 | TASK-007 |
| `apps/server/src/main/resources/mapper/<module>/*.xml` | MyBatis XML | 随模块 |
| `packages/shared/src/ipc.ts` | `window.icp` 契约与通道名常量 | TASK-009 |
| `packages/shared/src/api.ts` | API DTO、分页、SSE 事件类型 | TASK-003/009 |
| `packages/shared/src/constants.ts` | 错误码 → 中文文案、默认值常量 | Sprint 1/2 |
| `scripts/check-env.ps1` | 环境自检（§11） | TASK-004 |
| `scripts/{build-server,build-jre,build-installer}.ps1` | 构建封装 | TASK-012 |
| `scripts/{verify,smoke}.ps1` | 质量门禁 / 安装冒烟 | TASK-013 |

### 3.3 后端包结构（模块化单体，基线 §3.1）

```text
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

### 3.4 边界速记

- `apps/desktop` 只依赖 `packages/shared`（类型/常量），不直接依赖 `apps/server` 源码。
- `apps/server` 不感知 Electron；只通过 `ICP_*` 环境变量与 HTTP 契约交互。
- `packages/shared` 是**纯类型与常量**包，禁止放业务逻辑、禁止依赖 Node/Electron。
- `scripts/` 只做流程编排，不承载业务逻辑。
- 依赖方向与模块边界详见 ARCHITECTURE.md；本文只给开发期约束。

---

## 4. 开发脚本清单

基线 §11 规定的根脚本为：`check:env`、`dev`、`build`、`build:server`、`build:jre`、`build:installer`、`test`、`test:server`、`test:desktop`、`lint`、`verify`。脚本组合语义按基线 §11 / ADR-020 固定：`build` **仅**执行 electron-vite 三端构建；`build:installer` = `build:server` → `build:jre` → `build` → electron-builder 一次成包（执行前清理 `apps/server/target/`、`build/`、`dist/`、`apps/desktop/out/`）。下表在此基础上补充任务要求的 `test:e2e` 与 `format`（标注为设计补充），最终以根 `package.json` 与 TASK-PLAN 定稿为准。

| 脚本 | 用途 | 实际行为与产物 | 使用示例 / 注意 |
|---|---|---|---|
| `npm run check:env` | 环境自检 | 调用 `scripts/check-env.ps1`，逐项 PASS/WARN/FAIL，退出码 0/1（§11） | `npm run check:env`；首次搭建、换机、升级工具后必跑 |
| `npm run dev` | 开发模式 | 先构建后端 jar（`mvn.cmd -f apps/server/pom.xml -DskipTests package`，见 §2.3），再 `electron-vite dev`；spawn 系统 java + 本地 jar（基线 §4） | `npm run dev`；改 main/preload 会重启，renderer HMR |
| `npm run build` | 生产资源构建 | **仅** electron-vite 三端构建（ADR-020），产物 `apps/desktop/out/**`；不构建 jar/JRE、不生成安装包 | `npm run build`；仅需前端产物时使用 |
| `npm run build:server` | 仅构建后端 jar | `mvn.cmd -f apps/server/pom.xml -DskipTests package`（或 Wrapper，见 §2.3）→ `apps/server/target/interview-copilot-server-0.1.0.jar` | `npm run build:server`；改后端后单独跑，省时间 |
| `npm run build:jre` | 裁剪内置 JRE | `scripts/build-jre.ps1` 调 `jlink` 输出 `build/jre`（基线 §11） | `npm run build:jre`；需完整 JDK 与 jmods（§9.8） |
| `npm run build:installer` | 完整发布包（一次成包） | `build:server` → `build:jre` → `build` → electron-builder；执行前清理 `apps/server/target/`、`build/`、`dist/`、`apps/desktop/out/`；输出 `dist/InterviewCopilot-0.1.0-x64-setup.exe`（未签名） | 发版/验收前使用；耗时最长，不要手工拆步 |
| `npm run test` | 全量测试（不含 E2E） | 设计补充：`test:server` + `test:desktop` | 提交前跑；E2E 按影响面单独跑 |
| `npm run test:server` | 后端单测/集成测试 | `mvn.cmd -f apps/server/pom.xml test`；JUnit 5 + Mockito + 临时 SQLite | 改 Mapper/迁移/AI 适配器必跑 |
| `npm run test:desktop` | 前端单测 | Vitest 5.1.2（`apps/desktop/vitest.config.ts`，jsdom + @vue/test-utils） | 改 services/composables/store 必跑 |
| `npm run test:e2e` | Electron E2E | Playwright（@playwright/test 1.65.1）；设计补充：基线 §11 根脚本未单列，按任务要求补充，TASK-042 落地 | 依赖可运行产物，先 build |
| `npm run lint` | 静态检查 | ESLint 9.39.5 flat config 检查 `apps/desktop`、`packages/shared` 等 | 必须 0 error；warning 尽量清零 |
| `npm run format` | 格式化写回 | Prettier 3.10.1 按 `.prettierrc` 写回；设计补充：基线 §11 未单列 | 先 `format` 再 `lint`，避免格式噪声进 diff |
| `npm run verify` | 本地质量门禁 | `scripts/verify.ps1`：lint + test + `build`（electron-vite 三端构建；打包验证另跑 `build:installer`）；具体步骤 TASK-013 定稿（设计补充） | 推送/合并前必跑；失败不得合并 |

补充说明：

- **当前实现状态（2026-12-01，TASK-003 交付后）**：上表中 `check:env`、`lint`、`format` 已为**真实可用命令**（实测通过，见 `docs/reports/TEST-REPORT-V0.1.md`）；其余脚本（`dev`、`build`、`build:server`、`build:jre`、`build:installer`、`test`、`test:server`、`test:desktop`、`test:e2e`、`typecheck`、`verify`）为**显式未实现占位**——执行时打印 `TASK-0xx: not implemented` 并以退出码 **1** 结束，不存在"空跑即通过"。这些占位随 TASK-005/009/012/013/040/042 逐步替换为真实命令。
- **Prettier 作用域**：根 `.prettierignore` 排除了 `docs/`、`*.md` 与 `scripts/*.ps1`（人工排版/含中文注释），Prettier 只作用于代码与配置文件；`npm run format` 只做校验（`--check`），写回请显式执行 `npx prettier --write <file>`。
- **PowerShell 脚本编码**：含中文的 `.ps1` 必须保存为 **UTF-8 with BOM**（PS 5.1 按 ANSI 解析无 BOM 脚本会乱码并报语法错误）；`.editorconfig` 已对 `[*.ps1]` 声明 `charset = utf-8-bom`。
- **换行符**：由 `.gitattributes` 统一——文本文件 LF，`*.ps1/*.cmd/*.bat` 为 CRLF。
- 脚本统一由根 `package.json` 提供。需要只跑某个 workspace 的脚本时使用 `npm run <script> -w @interview-copilot/desktop` 之类的 workspace 形式，不要 `cd` 进去直接 `npx` 调工具（避免版本漂移与锁版失效）——设计补充。
- 根脚本内部并行/等待使用 `concurrently` 10.0.7、`wait-on` 9.5.1、`cross-env` 10.1.0（基线 §2.1）；开发者无需自己再装这些工具。
- 任何脚本行为变更（尤其 `dev`、`build`、`verify`）必须同步本文与 TEST-PLAN（门禁部分）。

### 4.1 典型命令组合

```powershell
# 日常开发
npm run check:env
npm run dev

# 提交前（小步）
npm run lint
npm run test:desktop      # 或 test:server，按改动范围
npm run test

# 推送/合并前
npm run verify

# 改后端 / 改迁移
npm run test:server
npm run build:server

# 仅构建 renderer/main/preload 产物
npm run build

# 发版/打包自测（一次成包：server jar + JRE + 三端构建 + NSIS）
npm run build:installer
```

### 4.2 脚本失败时的通用处理顺序

1. 看第一条报错，不要被后续级联错误带偏；
2. 区分「环境问题」（§9、`check:env`）与「代码问题」（lint/test 输出）；
3. 构建类失败先确认 `java -version`、`node -v`、磁盘空间、进程占用；
4. 不要通过跳过测试、注释校验、改锁版来"让脚本通过"；确属基线缺口时先补 ADR。

---

## 5. 后端开发

### 5.0 工程现状与路径前缀约定（TASK-005 交付后）

`apps/server` 已具备可运行骨架：`pom.xml`（Boot 3.5.16 / Java 21）、Maven Wrapper 3.10.0、`InterviewCopilotApplication`、`health/HealthController`、`application.yml`。

**路径前缀（重要，已定稿）**：`/api/v1` 由 `server.servlet.context-path` 统一提供，**Controller 内只写相对路径**：

```java
@RestController
public class HealthController {
    @GetMapping("/health")   // 实际对外路径 = /api/v1/health
    public HealthResponse health() { ... }
}
```

- **禁止**在 Controller 上再写 `@RequestMapping("/api/v1")`，否则会出现 `/api/v1/api/v1/...` 重复前缀。
- 集成测试中注意：Spring Boot 的 `TestRestTemplate` 会把 `context-path` 追加到根 URI，用相对路径 `/health` 实际请求的是 `/api/v1/health`；要验证前缀行为请使用**绝对 URL**（见 `HealthEndpointTest`）。

**本地启动与冒烟**：

```powershell
cd apps/server
.\mvnw.cmd -B test                 # 单测 + 集成测试（当前 11 个）
.\mvnw.cmd -B -DskipTests package  # 产出 target/interview-copilot-server-0.1.0.jar
java -jar target\interview-copilot-server-0.1.0.jar

# 另一个终端
Invoke-WebRequest http://127.0.0.1:18765/api/v1/health -UseBasicParsing

# 指定端口（Electron 启动时即通过 ICP_PORT 注入）
$env:ICP_PORT=18766; java -jar target\interview-copilot-server-0.1.0.jar
```

**当前后端行为**（TASK-056 复核，与实现一致）：

| 项 | 现状 |
|---|---|
| `health` 响应体 | 统一信封 `{success,data,traceId}`，`data = {status,version,db,startedAt}` |
| `health.db` | 执行 `SELECT 1` 探测：可用为 `UP`，异常为 `DOWN` |
| `@MapperScan` | 已声明且**限定 `annotationClass = Mapper.class`**（避免把 `CredentialService` 误当 Mapper 注册） |
| 令牌鉴权 | 已启用：仅放行 `GET /health` 与预检 `OPTIONS`；其余请求必须携带 `X-ICP-Token`，否则 401 `SECURITY_UNAUTHORIZED` |
| 端口 | 默认 18765，可由 `ICP_PORT` 覆盖；仅绑定 `127.0.0.1` |

### 5.1 分层规则

依赖方向固定为 **Controller → Service → Repository(Mapper) → SQLite**，禁止反向依赖与跨层跳跃：

| 层 | 职责 | 禁止 |
|---|---|---|
| `*Controller` | 路由映射、`@Valid` 参数校验、调用 Service、返回 `ApiResponse`/SSE | 写 SQL、写业务规则、直接抛 `RuntimeException`、返回 entity |
| `*Service` | 业务规则、事务边界（`@Transactional`）、编排 Mapper 与 AI 适配器、抛 `BusinessException` | 直接拼 SQL、感知 Electron/HTTP 细节 |
| `*Repository`（Mapper） | 只做数据访问，接口 + XML | 抛业务异常、在接口里写默认业务逻辑 |
| `entity` | 与表 1:1 的数据载体 | 暴露给 Controller 直接返回（避免泄漏 `credential_ref` 等） |
| `dto` | 请求/响应模型，`XxxRequest` / `XxxResponse` 后缀（设计补充） | 与 entity 混用、含明文凭据字段 |
| `ai/adapter/*` | 供应商协议实现，面向 `AiProtocolAdapter` 接口（基线 §8） | Service 直接依赖具体供应商实现 |

补充约束：

- 模块间不直接调用对方 Mapper，跨模块经 Service 或领域方法；
- `common/` 只放横切能力（`api`/`config`/`error`/`logging`/`util`），不得依赖业务模块；
- SQLite 单写者 + Hikari `maximum-pool-size=1`（ADR-009）：**禁止长事务**、禁止在事务内做 HTTP/AI 调用（流式问答尤其不能包在 `@Transactional` 里）。

### 5.2 新增一个后端模块的步骤

1. 在 DATABASE.md/基线 §6 确认表结构；需要新表时新增 Flyway 迁移（§5.4），V0.1 不创建 V3/V4 规划表；
2. 写 `entity`（与表列一一对应，时间 TEXT、布尔 INTEGER 0/1）；
3. 写 `repository` 接口（`@Mapper`）+ `resources/mapper/<module>/XxxMapper.xml`；
4. 写 `dto`（请求/响应，含校验注解）；
5. 写 `Service`（事务边界、业务规则、错误码）；
6. 写 `Controller`（`/api/v1/...`，只做参数→Service→响应）；
7. 检查错误码：需要新增时先登记基线 §7.4 + ADR，禁止临时字符串；
8. 补测试：Service 单测（Mockito）、Mapper/迁移集成测试、异常路径测试（TEST-PLAN 用例编号）。

### 5.3 MyBatis Mapper 编写约定

- 接口放在各模块 `repository` 包，加 `@Mapper`；启动类使用 `@MapperScan("com.interviewcopilot")` 按注解扫描（基线 §3.1）。
- XML 位于 `src/main/resources/mapper/<module>/*.xml`；`namespace` = 接口全限定名，语句 `id` = 方法名。
- 参数绑定一律 `#{}`，**禁止 `${}` 拼接**（SQL 注入）；动态 SQL 用 `<if>`/`<foreach>`；排序字段走白名单映射。
- 列名 `snake_case` ↔ 属性 `camelCase`：> 设计补充：由 TASK-007 配置 `map-underscore-to-camel-case=true` 统一处理；不要每个字段手写 `resultMap`，除非确需类型转换。
- 分页：`page` 从 1 开始、`size` 默认 20、最大 100（基线 §7）；SQL 用 `LIMIT #{size} OFFSET #{offset}`，总数单独 `COUNT(*)`；返回 `PageResult`。
- 时间写入/读取统一 ISO-8601 UTC TEXT；布尔 0/1；JSON 字段 TEXT。
- 禁止在 Controller 直接写 SQL、禁止引入 JdbcTemplate/MyBatis-Plus（基线未引入）。
- 测试：Mapper 测试用临时数据目录的 SQLite + 真实 Flyway 迁移（从零建库），不要 mock 数据库掩盖 SQL 错误。

### 5.4 Flyway 迁移规则（硬性）

- 位置：`classpath:db/migration`；已应用 `V1__init_schema.sql`、`V2__seed_providers_and_prompts.sql`（基线 §6.3）。
- **只能新增** `V<递增序号>__<snake_case_描述>.sql`（如 `V3__knowledge_base.sql`），编号严格递增（`out-of-order=false`）。
- **禁止修改、重命名、删除** 历史迁移文件：`validate-on-migrate=true` 会因 checksum 变化导致启动失败（`DB_MIGRATION_FAILED`，应用拒绝启动）。禁止改 `flyway_schema_history` 表。
- 配置固定：`baseline-on-migrate=false`、`validate-on-migrate=true`、`clean-disabled=true`、`out-of-order=false`。
- V0.1 **不创建** `V3__knowledge_base.sql` / `V4__mock_interview.sql`（基线标注"规划中"），属 V0.2+。
- SQLite 不支持大量 `ALTER`：变更表结构用"建新表 → 复制数据 → 删旧表 → 改名"重建模式，并在迁移注释说明原因与影响。
- 内置数据（`is_builtin=1` 的供应商/提示词、默认设置）变更通过**新迁移** upsert，不回改 V2。
- 每个新迁移必须配迁移测试（TASK-007 建立的基础设施：空库 → 执行全部迁移 → 断言表/索引/种子数据）。

### 5.5 统一响应、异常与 traceId

非 SSE 接口统一结构（基线 §7）：

```json
{ "success": true, "data": { }, "traceId": "3f6c1d0a-..." }
{ "success": false, "error": { "code": "AI_PROVIDER_TIMEOUT", "message": "...", "details": {} }, "traceId": "3f6c1d0a-..." }
```

- `common/api`：`ApiResponse<T>`（静态工厂 `ok(data)` / `fail(...)`）、`PageResult<T>`（`{items,total,page,size}`）。
- Controller 只抛 `BusinessException(ErrorCode, message, details)`；`GlobalExceptionHandler`（`@RestControllerAdvice`）统一转换：参数校验 → `COMMON_VALIDATION_FAILED` + `details.fields`；未预期异常 → `COMMON_INTERNAL_ERROR`（日志 ERROR 带堆栈，响应**不**含堆栈/类名）。
- 错误码是稳定枚举（基线 §7.4）：新增必须登记 ADR 并同步 API.md/TEST-PLAN；禁止临时字符串、禁止把供应商原始报文直接透传（可能含敏感信息）。
- `traceId`：`TraceIdFilter` 为每个请求生成 UUID，写入 MDC 供日志引用，并放入响应体；SSE 响应不加 `ApiResponse` 外壳，流内错误用 `error` 事件（基线 §7.3）。
- `LocalTokenFilter` 的 401/403 也按统一错误结构返回（不经过 Controller）；`/api/v1/health` 公开。
- 设计补充：`TraceIdFilter` 是否同时回写 `X-Trace-Id` 响应头由 TASK-006 定稿，本文不预先规定。

### 5.6 日志规范

- 使用 SLF4J（`LoggerFactory.getLogger(...)`）。**禁止** `System.out` / `System.err`、禁止 `printStackTrace()`、禁止空 `catch`。
- 级别：ERROR（需人工介入/未预期异常）、WARN（可恢复异常、降级、重试、凭据降级）、INFO（启动/关闭/迁移/生命周期/关键业务节点）、DEBUG（开发期细节，生产默认关闭）、TRACE 不使用。
- 格式必须带时间、级别、线程、`traceId`、logger、消息。> 设计补充：落地 TASK-006 参考 pattern `%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX} %-5level [%thread] [%X{traceId}] %logger{36} - %msg%n`；滚动策略与保留天数同样由 TASK-006 定稿。
- 文件位置：`logs/server.log`（位于 `ICP_DATA_DIR` 下，如 `%APPDATA%\InterviewCopilot-dev\logs\server.log`）；`ICP_LOG_DIR` 可选覆盖；主进程日志 `logs/main.log`（electron-log）；启动失败日志必须落盘（基线 §4）。
- 脱敏：令牌、API Key、`Authorization`/`x-api-key` 值、`sk-...`、`Bearer ...` 一律不得进日志；异常 message 不含明文凭据；提示词/回答默认不写日志（`privacy.logPromptContent=false`）；`ai_call_log` 不存内容（基线 §6.1/§9.7）。
- 用户输入写日志前清理换行与控制字符，避免日志注入（设计补充）。

### 5.7 本地调试

- **日志**：dev 下 `%APPDATA%\InterviewCopilot-dev\logs\main.log`、`server.log`；prod 为 `%APPDATA%\InterviewCopilot\logs\`。实时查看：

```powershell
Get-Content -Path "$env:APPDATA\InterviewCopilot-dev\logs\server.log" -Wait -Tail 100
```

- **端口**：dev 默认从 18765 起选，占用则回退 18766–18774；实际端口从 `window.icp.backend.getEndpoint()` 的 `apiBase` 或 `main.log` 获取。健康检查 250 ms 一次、总超时 45 s（基线 §4）。
- **接口调试**：先经 `icp:backend:get-endpoint` 拿到 `{apiBase, token}`，再请求；除 health 外都要带 `X-ICP-Token`。不要手工猜令牌，也不要把令牌写进脚本文件或 Issue。
- **JDWP 5005（设计补充：基线未定义调试端口）**：V0.1 默认不开放 JDWP。需要断点调试后端时，二选一：
  1. 手工只启动后端：设置 `ICP_DATA_DIR` / `ICP_PORT` / `ICP_LOCAL_TOKEN` 后执行 `java -agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:5005 -jar apps\server\target\interview-copilot-server-0.1.0.jar`，IDE 远程 attach `127.0.0.1:5005`；
  2. 通过 `ICP_JAVA_BIN` 指向仅用于调试的包装脚本（基线允许该变量覆盖 java 路径，TASK-011 定义），由包装脚本加 JDWP 参数。若 TASK-011 确认 spawn 不支持 `.cmd` 包装，则需新增 `ICP_JAVA_OPTS` 类开关并登记 ADR。
  JDWP 只绑定 `127.0.0.1`，**不得**进入生产构建与安装包；调试结束移除包装/参数。
- **前端调试**：renderer 用 DevTools；main/preload 的调试方式以 TASK-009 确定的 electron-vite 配置为准，本文不展开。
- **冒烟验证**：`scripts/smoke.ps1`（TASK-013）用于打包后的"安装 → 启动 → 健康 → 退出"链路，见 TEST-PLAN.md。

### 5.8 SQLite 查看工具建议

- **推荐 DB Browser for SQLite**：免费、跨平台、支持以只读方式打开数据库；也可以用命令行 `sqlite3` 或 IntelliJ IDEA / DataGrip 的数据库工具。**不建议**用 VS Code 扩展直接写库（易长期持有连接造成锁），更不要用在线工具上传数据库。
- 数据库路径：prod `%APPDATA%\InterviewCopilot\data\interview-copilot.db`；dev `%APPDATA%\InterviewCopilot-dev\data\interview-copilot.db`。
- WAL 模式（ADR-014）：存在同名 `-wal` / `-shm` 伴生文件；备份/拷贝必须同时带上三件套，或先执行 `PRAGMA wal_checkpoint(TRUNCATE);`。不要只拷 `.db` 就断定数据完整。
- 只读查看：`flyway_schema_history`（迁移历史）、7 张业务表、索引；**禁止**手工改 schema、改迁移历史、写种子数据（用新迁移代替）。
- 需要写库时先关闭应用与 dev 进程，否则容易 `SQLITE_BUSY`（§9.4）。常用核对：`PRAGMA journal_mode;`（预期 `wal`）、`PRAGMA foreign_keys;`（预期 `1`）、`PRAGMA busy_timeout;`（预期 `5000`）。

### 5.9 安全边界（开发期必读）

- API Key 明文只允许出现在：用户输入、Java 进程内存、Windows Credential Manager；渲染进程/主进程/数据库/日志均无明文（基线 §9.1）。
- 凭据通过 `security/credential/CredentialService` 解析，发送请求前才取用；不要在 Controller/Service 里自行 new 客户端或缓存明文。
- 本地 API 仅 `127.0.0.1` + 32B 随机令牌 + 常量时间比较；不要为方便调试改绑 `0.0.0.0` 或关闭 token 校验，这类改动一律拒绝合并。
- 详细威胁模型与验收清单见 SECURITY.md。

---

## 6. 前端开发

### 6.1 electron-vite 三端结构

- `apps/desktop/electron.vite.config.ts` 同时定义 **main / preload / renderer** 三端构建；产物为 `out/main`、`out/preload`、`out/renderer`。`electron-builder.yml` 的 `files` 只包含 `out/**`（基线 §11）。
- **dev**：renderer 由 Vite dev server（`http://localhost:5173`）承载，支持 HMR；main/preload 变更由 electron-vite 触发热重启；Electron 主进程加载 dev URL。**prod**：renderer 以 `file://` 加载 `out/renderer/index.html`（生产 CSP 允许 `connect-src 'self' http://127.0.0.1:*`，CORS 允许 `Origin: null`）。
- dev/prod 区分：主进程侧用 `isDev`（`icp:app:get-info` 返回 `isDev` 供 UI 展示）；renderer 侧用 `import.meta.env.DEV`。不要用 `process.env.NODE_ENV` 猜环境。
- 三端共享类型/常量都来自 `packages/shared`；不要在 renderer 里 `import electron` 或 Node 内置模块。

### 6.2 main / preload / renderer 边界

| 进程 | 可以做什么 | 不可以做什么 |
|---|---|---|
| main | 单实例锁、选端口、生成令牌、spawn Java、健康轮询、窗口/托盘/快捷键/剪贴板、CSP 与导航拦截、写日志 | 承载业务 UI、直接读写业务数据库 |
| preload | 用 `contextBridge.exposeInMainWorld('icp', ...)` 暴露白名单方法；类型收口 | 暴露 `ipcRenderer` 本体、暴露任意通道调用、暴露 Node API、写业务逻辑 |
| renderer | 渲染 UI、`window.icp` 调用、HTTP/SSE 访问 `127.0.0.1` | 读写文件、spawn 进程、require/import Node 模块、把令牌写入 localStorage/IndexedDB |
| shared | 纯类型、常量、错误码文案 | 任何运行时副作用、依赖 Electron/Node |

Electron 安全开关固定：`contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、`webviewTag:false`、`webSecurity:true`；两窗口均**不**启用 `setContentProtection`（产品红线）。CSP 注入、`setWindowOpenHandler` deny、`will-navigate` 拦截由 main 负责，renderer 不重复实现（基线 §9）。

### 6.3 `window.icp` 使用方式

通道与载荷以基线 §5 为准（`icp:<domain>:<action>` / `icp:event:<name>`）；类型定义在 `packages/shared/src/ipc.ts`。

> 设计补充：preload 暴露的方法名按 `domain.action` 驼峰映射（如 `app.getInfo()`、`backend.getEndpoint()`、`clipboard.writeText({text})`），最终名称以 `packages/shared/src/ipc.ts` 与 preload 实现为准；三处（shared 类型、preload、main handler）必须同步修改。

```ts
// 示例（renderer）：获取端点后调用本地 API，令牌只放内存
const ep = await window.icp.backend.getEndpoint()
const res = await fetch(`${ep.apiBase}/chat/sessions?page=1&size=20`, {
  headers: { 'X-ICP-Token': ep.token }
})

// 订阅后端状态事件；组件卸载时取消订阅（若 preload 返回 unsubscribe）
const off = window.icp.backend.onStatus((s) => {
  // s.status: 'STARTING' | 'READY' | 'FAILED' | 'STOPPED'
})
onUnmounted(() => off?.())
```

- 剪贴板：优先 `window.icp.clipboard.writeText`，失败再降级 `navigator.clipboard`（基线 §10）。
- 外链：必须经 `window.icp.app.openExternal({ url })`，仅 http/https；禁止在 renderer 里直接 `window.open`（会被 main 拦截）。
- 禁止用 `any` 访问 `window.icp`；全局类型在 renderer 的类型声明中补充，或在 shared 导出 `IcpApi` 后挂到 `Window`。

### 6.4 路由与 Pinia 约定

- 使用 **hash 路由**（`createWebHashHistory`），生产 `file://` 场景才可用。路由（基线 §5）：`/`（问答）、`/history`、`/providers`、`/settings`、`/about`、`/floating`（悬浮窗专用）。
- 布局：`MainLayout`（主窗口自绘标题栏 + 侧栏）与 `FloatingLayout`；`/floating` 只允许悬浮窗加载。views 只做页面装配，复杂 UI 拆到 `components/`。
- Pinia store：`session`（会话/消息/流式状态）、`provider`（供应商/模型/当前选择）、`settings`（设置、快捷键）、`ui`（主题、悬浮窗 UI、全局提示）。统一 setup 风格 `defineStore('session', () => { ... })`。
- 数据流：组件 → store action → `services/*-api.ts` → 本地 HTTP；组件不直接写 `fetch`，store 不直接操作 DOM。
- 状态规则：业务数据只经后端；窗口尺寸/位置存主进程 `window-state.json`（ADR-012）；**密钥永不进入前端状态**；不使用 localStorage 保存任何敏感信息。
- 错误处理：service 统一抛 `ApiError`（含 `code`、`message`、`retryable`），UI 用 shared 的"错误码 → 中文文案"映射展示；流错误保留已生成内容（基线 §10）。
- 设计补充：视图建议懒加载（`() => import(...)`）以降低首屏；404 统一重定向 `/`；路由切换时注意取消未完成 SSE。

### 6.5 组件规范

- 目录：`components/chat`、`components/provider`、`components/common`（基线 §3）。页面级组件放 `views/`，可复用组件下沉到 `components/`。
- 文件与组件名一律 **PascalCase 且多词**（如 `MessageList.vue`、`ProviderForm.vue`）；事件名用 kebab-case（`@send-message`）；props/emits 必须显式 TS 类型。
- 一致使用 `<script setup lang="ts">`；一个文件一个组件；模板保持简单，复杂表达式提炼为 `computed`/方法；组件超过约 300 行考虑拆分（设计补充）。
- 关键操作（删除会话、清空消息、覆盖 Key、退出）必须有确认；可访问性要求见基线 §10。
- 组件内不写死中文文案以外无需国际化的文本？——V0.1 仅中文 UI，文案集中在 shared 常量或组件内，禁止散落魔法字符串（设计补充）。

### 6.6 Element Plus 按需导入

- 通过 `unplugin-vue-components` + `unplugin-auto-import` 自动导入 Element Plus 组件与 API（基线 §10）。> 设计补充：基线未给这两个插件具体版本，TASK-009 在 Sprint 0 锁定并记录；不要自行安装最新版。
- 模板中直接使用 `<el-button>`、`<el-dialog>` 等；`ref`/`computed`/`watch`、`ElMessage`/`ElMessageBox` 等由自动导入提供；需要显式导入时从 `element-plus` 引入。
- 样式：按需样式由 resolver 处理；主题覆盖集中在 `styles/element-theme.css`，用 CSS 变量与 `:deep()` 限定作用域。**不要**再全量 `import 'element-plus/dist/index.css'`，否则破坏按需与主题一致性。
- 图标统一用 `@element-plus/icons-vue` 2.3.2，不在模板里手写 SVG 图标（产品图标除外）。
- 自动生成的 `components.d.ts` / `auto-imports.d.ts` 是否提交以 TASK-009 约定为准（设计补充；若提交，需保证 lint/tsc 通过）。

### 6.7 Tailwind 3.4 约定

- 锁 `tailwindcss@3.4.19`（ADR-003）；`tailwind.config.ts` 的 `content` 覆盖 `src/**/*.{vue,ts}` 及必要入口文件；`postcss.config.cjs` 仅含 tailwindcss + autoprefixer。
- **`preflight: false`**：避免 Tailwind 的 reset 与 Element Plus 冲突；自写 reset 放 `styles/tailwind.css`（基线 §10）。新增全局样式前先确认不会覆盖 Element Plus。
- 主题：`app.theme=system` 默认，支持浅色/深色切换；具体 class/变量方案由 TASK-010 定稿。颜色、间距、圆角使用统一 tokens，避免随手魔法值。
- 动态拼接 class 时必须保证类名能被 `content` 扫描或走安全映射表，不要用字符串模板拼出运行时类名。
- 不引入 Tailwind 插件生态（设计补充），确需引入须 ADR。

### 6.8 Markdown 渲染安全流程

AI 输出属于不可信内容，渲染流程固定为：

```text
原始 Markdown
  → markdown-it 渲染（html:false，代码高亮 highlight.js）
  → DOMPurify.sanitize（白名单）
  → v-html 挂载
```

- 顺序不可颠倒：**禁止**直接 `v-html` AI 原文，禁止"先挂载再清洗"。
- markdown-it 15.0.3 配置 `html:false`、`linkify:true`；代码块用 highlight.js 11.12.0 高亮；图片默认转成链接（不渲染远程图片，避免外链追踪/隐私泄漏），外链点击二次确认后经 `icp:app:open-external` 打开（仅 http/https）。
- DOMPurify 3.5.0 使用白名单配置（设计补充）：允许基础排版/代码/表格标签，移除 `script`、`iframe`、`style`、`on*` 事件属性、`javascript:` URL；清洗后再做增强处理。
- 流式渲染时先按 80 ms 节流再渲染 Markdown（基线 §10），避免每个 token 全量重排；高亮放在节流后的完整片段上执行。
- 单测必须覆盖 XSS payload（`<img onerror>`、`javascript:` 链接、`<script>`），断言被清除（TEST-PLAN 用例）。

### 6.9 SSE 解析模块（`services/sse-parser.ts`）用法

- 使用 `fetch` + `response.body.getReader()` + `TextDecoder` 流式解析，**不用** `EventSource`（需 POST + 自定义头 + AbortController，ADR-007）。
- 职责边界：`sse-parser.ts` 只负责"字节流 → SSE 事件（event/data）"；业务状态机放 `composables/useSseChat.ts`；HTTP 头与 base 由 `services/http.ts` 统一注入。
- 输入：`POST ${apiBase}/chat/completions`，`Content-Type: application/json`、`Accept: text/event-stream`、`X-ICP-Token`，body 见基线 §7.2；可传 `AbortSignal`。
- 解析规则：按行处理 `event:` / `data:`，空行派发事件；忽略注释心跳 `: ping`（服务端每 15 s 发送）；处理跨 chunk 半行与 UTF-8 多字节边界；`JSON.parse` 失败视为协议错误并终止该流，不向 UI 抛出未捕获异常。
- 事件（基线 §7.3）：`start`（requestId/sessionId/messageId）、`delta`（content）、`reasoning`、`usage`、`done`（finishReason）、`error`（code/message/retryable）。
- 取消：`AbortController` 中断读取 + 调 `POST /chat/requests/{requestId}/cancel`；服务端发 `done(cancelled)` 且消息 `CANCELLED`，前端保留已生成内容。
- 渲染侧：`useSseChat` 按 50 ms 或 24 字符批量 flush 到响应式变量（基线 §10）；用户上滚时暂停自动滚动并显示"回到底部"（`useAutoScroll`）。
- 安全：令牌只在内存中传给 fetch，禁止拼进 URL query、禁止打印到控制台或日志。
- 单测覆盖：正常事件序列、分包/半行、心跳、`error` 事件、取消、JSON 损坏（TEST-PLAN）。

---

## 7. 代码规范

### 7.1 Java 规范

- **命名**：包全小写（`com.interviewcopilot.<module>`）；类/接口/枚举 PascalCase；方法/变量 camelCase；常量 `static final` 全大写 SNAKE_CASE；数据库列 `snake_case`；测试类 `XxxTest`。DTO 用 `XxxRequest` / `XxxResponse` 后缀（设计补充）。
- **异常**：业务失败一律 `throw new BusinessException(ErrorCode, message, details)`；禁止 `throw new RuntimeException("...")` 表达业务错误；禁止空 `catch`、禁止吞异常；受检异常要么转换为业务异常，要么在方法签名声明；catch 后必须记录日志或重新抛出。
- **不可变**：能 `final` 就 `final`；DTO/值对象优先 `record`；方法返回集合时返回空集合而非 `null`；禁止可变静态状态；依赖注入用构造器注入 + `final` 字段，不用字段注入。
- **禁止清单**：`System.out` / `System.err`、`printStackTrace()`、魔法错误码字符串、Controller 写业务、SQL 字符串拼接、明文 Key/令牌进日志或异常 message、无理由 `@SuppressWarnings`。
- **其他**：方法职责单一（建议 ≤50 行，设计补充）；公共 API 写 Javadoc；`TODO` / `FIXME` 必须带任务号（如 `// TODO(TASK-041): ...`）；`equals`/`hashCode` 成对实现。
- **格式化**：`.editorconfig` 约定 4 空格缩进、LF、UTF-8；Java 用 IDE 默认格式化（基线未引入 Maven format 插件，不额外新增，设计补充），提交前保证 diff 无格式化噪声。

### 7.2 TypeScript / Vue 规范

- **tsconfig `strict: true`**；禁止隐式 `any`；`any` 仅允许出现在不可控的第三方边界并注释理由，优先 `unknown` + 类型守卫/断言函数。
- **命名**：组件 PascalCase 多词；变量/函数 camelCase；类型/接口/枚举 PascalCase（不强制 `I` 前缀）；常量 SNAKE_CASE 或 `as const`；文件名与默认导出的组件同名。
- **组合式 API**：统一 `<script setup lang="ts">`，不写 Options API；跨组件复用逻辑抽 `composables/`；props/emits 必须显式类型；不要用 `this`。
- **禁止清单**：未 sanitize 的 `v-html`、把令牌/密钥放 store 或 localStorage、在模板里写副作用、跨组件直接改 store state（必须走 action）、用 `any` 绕过类型、用 `@ts-ignore` 代替修复（确需用 `@ts-expect-error` 并注释）。
- **类型来源**：API DTO 来自 `packages/shared/src/api.ts`，IPC 契约来自 `ipc.ts`，错误码文案来自 `constants.ts`；禁止在组件里重复定义同名类型。
- **导入顺序**（设计补充，由 ESLint 约束）：Node/Electron 内置 → 第三方 → `@interview-copilot/shared` → 本包别名 → 相对路径；禁止循环依赖。

### 7.3 注释与文档

- 注释解释**为什么**，不复述代码；公共函数/服务写 JSDoc（`@param`、`@returns`、`@throws`）；复杂 SQL、迁移脚本、AI 适配器解析逻辑必须写注释说明协议细节。
- 临时取舍、待确认设计用 `TODO(TASK-xxx): 说明`，并在对应 TASK 关闭；禁止长期悬挂无主 TODO。
- 文档同步责任：改 API → 更新 API.md；改表/迁移 → DATABASE.md；改 IPC → ELECTRON.md 与 shared；改环境/命令/脚本 → 本文；改测试策略 → TEST-PLAN.md。文档与基线冲突时先改基线（走 ADR），不允许"文档各自表述"。
- 禁止在代码、注释、测试数据、示例中写入真实密钥、令牌、个人隐私或内网地址。

### 7.4 格式化（Prettier / ESLint）

- **Prettier 3.10.1**：根 `.prettierrc` 为唯一格式来源（单引号、尾随逗号、行宽等以配置为准，本文不另立标准）。`npm run format` 写回；提交前建议对改动文件执行。
- **ESLint 9.39.5 flat config**（`eslint.config.js`）：typescript-eslint 8.74.0 + eslint-plugin-vue 10.12.1 + vue-eslint-parser 10.4.2，覆盖 `apps/desktop`、`packages/shared`（及脚本，设计补充）。
- 门禁：`npm run lint` 必须 **0 error**；warning 尽量清零；禁止无理由 `eslint-disable`；确需禁用时写单行注释说明原因与任务号。
- 推荐编辑器安装 ESLint/Prettier 插件并开启保存格式化（设计补充），减少 review 中的格式噪音；不要用编辑器插件覆盖仓库配置。

### 7.5 提交信息（Conventional Commits）

- 格式：`type(scope): subject`。type 取 `feat` / `fix` / `docs` / `style` / `refactor` / `perf` / `test` / `build` / `ci` / `chore` / `revert`；scope 取 `server` / `desktop` / `shared` / `scripts` / `docs` / `repo`；subject 简洁（建议 ≤50 字，不加句号）。
- body 说明动机、影响面、测试情况；footer 关联任务：`Refs: TASK-025`；破坏性变更写 `BREAKING CHANGE:`。
- 示例：

```text
feat(server): 新增供应商连通性测试接口

- 走模型列表优先，不产生对话费用
- 超时复用 AppProperties 配置

Refs: TASK-025
```

- 一次提交只做一件事；禁止提交 `node_modules/`、构建产物、日志、`.env`、密钥；禁止 "wip"/"update" 等无信息提交进入 `main`（可用草稿 PR 暂存）。

### 7.6 分支模型

- `main` 为唯一长期分支，始终可构建、可发布；受保护，禁止直接 push（设计补充，实际保护规则由仓库托管平台配置）。
- 功能分支：`feat/TASK-xxx-短描述`；缺陷：`fix/TASK-xxx-短描述`；文档/杂项：`docs/TASK-xxx-短描述`、`chore/TASK-xxx-短描述`。一律从最新 `main` 切出，一个任务一个分支。
- 合并：TASK 达到 DoD（§7.8）+ PR 审查通过后合并；推荐 squash merge 保持 `main` 线性历史（设计补充）；合并后删除分支。
- 冲突：作者自行 rebase 最新 `main` 解决，解决后**重跑** lint 与相关测试，不允许用"覆盖对方代码"方式解决。
- 版本标签：Sprint 4 完成验收后打 `v0.1.0`（设计补充）；`CHANGELOG.md` 按 Keep a Changelog 更新。
- 紧急修复：`fix/...` 仍走 PR 与验证，不跳过 lint/test。

### 7.7 PR 审查清单

- [ ] 改动范围与 TASK 描述一致，单一职责，无明显无关重构；
- [ ] **无产品红线功能**（隐藏 AI 痕迹、录屏隐藏、OCR 窃取、键鼠注入、对抗监考等）；
- [ ] 未新增原生 Node 模块 / pnpm / 未改锁版（例外需 ADR 编号）；
- [ ] Java：分层正确、只抛业务异常、错误码已登记、无 `System.out`、无 SQL 拼接；
- [ ] Flyway：只新增 `Vn__`、未改历史脚本、附带迁移测试；
- [ ] Vue/TS：`strict` 无破坏、无 `any` 滥用、`v-html` 已 sanitize、令牌未落盘；
- [ ] IPC / API / DTO 与 ELECTRON.md、API.md、shared 类型一致；
- [ ] 测试：新增/更新用例并通过，无 `skip`/注释掉的测试，无伪造执行结果；
- [ ] 日志与错误信息无敏感信息，用户可读错误有中文映射；
- [ ] 文档已按影响更新；提交信息规范、历史可读；
- [ ] 性能与资源：无阻塞主线程的同步 IO、无泄漏的定时器/监听器/SSE 连接；
- [ ] 安全：CSP、导航拦截、WAL/连接池、凭据处理未被削弱。

### 7.8 DoD（完成定义）

一个 TASK 只有同时满足下列条件才可标记 **DONE**：

1. 实现符合 TASK 验收标准，代码已合并到 `main`；
2. 新增/变更逻辑有单元测试覆盖关键路径（含异常路径），测试真实通过；
3. 受影响的集成/E2E 已回归，或明确记录不在本次范围；
4. `npm run lint` 与 `npm run verify` 通过；
5. 无新增阻塞性 TODO（或已拆出后续 TASK 并登记 TASK-PLAN）；
6. 文档按需同步（API/DATABASE/ELECTRON/DEVELOPMENT/TEST-PLAN）；
7. TASK-PLAN 中该任务状态更新为 DONE，并记录变更文件；
8. 安全与隐私检查通过（密钥、日志脱敏、CSP）；
9. PR 审查通过且评论全部关闭；
10. 可回滚：迁移、配置、依赖变更在 PR 中有回滚说明。

---

## 8. 开发工作流

流程与产物/检查点如下（详细任务展开见 `TASK-PLAN.md`，测试用例见 `TEST-PLAN.md`）：

| # | 阶段 | 输入 | 动作 | 产物 | 检查点 |
|---|---|---|---|---|---|
| 1 | 需求分析 | PRD.md 功能编号（FR-xx）、基线 §0/§12 | 读懂场景、边界、非目标；澄清歧义 | 需求澄清结论（Issue/PR 描述） | 范围、验收标准、非目标明确；不触碰产品红线 |
| 2 | 技术设计 | ARCHITECTURE / API / DATABASE / AI-INTEGRATION 相关章节 | 确定模块、表、接口、错误码、IPC 契约 | 设计说明（PR 描述或 ADR） | 与基线一致；不擅自引入技术栈 |
| 3 | 任务拆分 | TASK-PLAN.md、当前 Sprint | 按基线固定字段（ID/名称/需求描述/技术实现/前置依赖/修改文件/验收标准/测试用例/状态）拆分 | 更新后的任务条目 | 依赖正确、可独立验收、粒度可控（设计补充：建议 ≤2 人日） |
| 4 | 实现 | 设计说明、任务条目 | 建分支、编码、小步提交 | 可运行的代码变更 | 编译/类型检查通过；未越界改动 |
| 5 | 单元测试 | 变更点、TEST-PLAN 用例 | 编写/更新 UT，跑相关测试 | 测试代码 + 通过结果 | 关键路径与异常路径有断言；测试真实执行 |
| 6 | 集成测试 | 影响面 | 后端集成测试、前后端联调、E2E/冒烟 | 联调记录、测试结果 | 启动→健康→SSE→持久化等关键链路正常 |
| 7 | 代码审查 | PR + §7.7 清单 | 审查、评论、修改、复审 | 审查记录与结论 | 清单逐项通过；评论闭环 |
| 8 | 更新文档 | 实现变更 | 更新受影响文档与 CHANGELOG（发布时） | 文档 diff | 文档与实现一致；无基线冲突 |
| 9 | 验收 | TEST-PLAN 验收清单、冒烟脚本 | 按验收清单逐项核验，必要时打包冒烟 | 验收记录；TASK 状态 DONE | 验收项全过；可交付、可回滚 |

- 状态流转：`TODO → IN_PROGRESS → DONE`，受阻时置 `BLOCKED` 并写明原因与解除条件（基线 §12）。
- 每日同步：更新 TASK-PLAN 状态字段；阻塞超过 1 天升级给 Lead。
- Sprint 0 固定为 TASK-001 → TASK-014（仓库/环境/后端骨架/Flyway/Electron 骨架/托管 Java/打包骨架/冒烟），本文 §2 正是 Sprint 0 的"人肉版"步骤说明；后续 Sprint 见基线 §12。
- 提交 PR 前自查：§7.7 + §7.8；PR 描述包含"做了什么、怎么验证、影响面、关联 TASK"。

---

## 9. 调试与常见问题（Windows 特有）

### 9.1 Node 版本不符

- **现象**：`npm install` 报 `EBADENGINE`；`vite` 启动报 `Vite requires Node.js version 22.12+`；ESLint/TS 行为异常。
- **原因**：系统装了多个 Node，当前 PATH 指向旧版本；未按 `.nvmrc` 切换。
- **处理**：`node -v` 必须为 `v24.18.0`。用 nvm-windows 或 fnm 安装并切到 24.18.0（设计补充工具选择），重开终端；不要用 corepack/pnpm。`npm -v` 应为 11.16.0。
- **验证**：`npm run check:env` 中 E03/E04 为 PASS。

### 9.2 Java 未找到 / JAVA_HOME 错误

- **现象**：dev 启动报 `spawn java ENOENT`；Maven 报 `JAVA_HOME is not set` 或 `No compiler is provided in this environment`；jlink 找不到。
- **原因**：PATH 无 java、`JAVA_HOME` 指向 JRE 或旧 JDK、路径含空格未加引号。
- **处理**：设置 `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\`，把 `%JAVA_HOME%\bin` 加入 PATH，重开终端；`java -version` 应输出 `21.0.12.1`；`.\mvnw.cmd -v` 复核。脚本内引用 java 一律写 `"$env:JAVA_HOME\bin\java.exe"`。
- **验证**：`npm run check:env` E06/E07 PASS；`jlink --version` 可执行（说明有 jmods）。

### 9.3 端口 18765 被占用

- **现象**：启动日志显示实际端口是 18766 及以后；极端情况 18765–18774 全被占导致启动失败。
- **原因**：上一次 Electron/Java 未退干净，或其他软件占用；这是**预期可回退**行为（基线 §4：最多 10 次尝试）。
- **处理**：无需改配置。排查：`Get-NetTCPConnection -LocalPort 18765 -State Listen | Select-Object OwningProcess`，再用 `Get-Process -Id <pid>` 确认是否为本项目残留，确认后再结束。前端不要写死 18765，一律用 `backend.getEndpoint()` 的 `apiBase`。
- **验证**：dev 启动后从端点取到实际端口，`/api/v1/health` 返回 200。

### 9.4 SQLite 数据库锁

- **现象**：`SQLITE_BUSY` / `database is locked`；接口返回 `COMMON_DB_BUSY`；启动迁移偶发失败。
- **原因**：外部数据库工具持有写连接；手工启动的 Java 进程残留；事务过长；杀进程导致 WAL 未正常释放。
- **处理**：用只读方式打开 DB Browser；结束残留 java/electron；重启应用；**不要**通过调大 Hikari 连接数"解决"（SQLite 单写者，ADR-009 固定 `maximum-pool-size=1`）。备份前先停应用，并同时备份 `.db`、`-wal`、`-shm`。损坏怀疑时不要手工改库，保留现场并报 Lead。
- **验证**：`PRAGMA journal_mode;` 返回 `wal`、`PRAGMA busy_timeout;` 返回 `5000`；应用读写正常。

### 9.5 Credential Manager 访问失败

- **现象**：保存 Key 返回 `CONFIG_CREDENTIAL_WRITE_FAILED`；默认不保存并提示失败；仅当用户明确确认后才降级 DPAPI，设置页持续展示"降级存储"状态。
- **原因**：Windows Credential Manager 服务（VaultSvc）未运行、组策略限制、远程会话/权限问题。
- **处理**：`services.msc` 确认 Credential Manager 服务运行（需管理员）；仅在本机登录会话操作。失败时按基线 §9.2 **默认不保存并提示失败**，不自动降级；仅在用户明确确认后，才由 `DpapiFallback` 写入 `secrets/<providerCode>.bin`，并在设置页持续展示"降级存储"状态（ADR-019）。**禁止**为绕过问题把明文 Key 写进配置文件、环境变量或数据库。凭据相关代码改动需 SECURITY.md 评审。
- **验证**：重新保存后 `GET /api/v1/providers` 只返回 `hasCredential` 与末 4 位 `keyHint`，无明文（降级时设置页另显示"降级存储"状态）。

### 9.6 Electron / Maven 下载慢或超时

- **现象**：`npm install` 后 `node_modules/electron` 没有 `dist/electron.exe`；首次启动 Electron 卡住；electron-builder 下载 NSIS/winCodeSign 超时；Maven 依赖下载缓慢。
- **原因**：GitHub / 境外源网络慢；代理未配置。
- **重要澄清（TASK-005 实测）**：**Electron 45 已移除 `postinstall`**，改为首次 `require('electron')` 时懒下载（`index.js` → `install.js`）。因此：
  - `npm install` 不再触发 Electron 二进制下载，`dist/` 缺失属正常现象；
  - `npm approve-scripts electron` **无效**（该包无 install script 可批准）；
  - 正确做法是显式执行安装脚本或先设置镜像再启动。
- **处理（设计补充：只改下载源，不改锁版与校验）**：

```powershell
# 1) 设置镜像（当前终端生效）
$env:ELECTRON_MIRROR = "https://npmmirror.com/mirrors/electron/"
$env:ELECTRON_BUILDER_BINARIES_MIRROR = "https://npmmirror.com/mirrors/electron-builder-binaries/"

# 2) 显式下载 Electron 二进制（TASK-005 实测：默认源 1 小时未完成，镜像源 18 秒完成）
node node_modules\electron\install.js

# 3) 验证
node_modules\.bin\electron.cmd --version   # 期望 v45.5.0
```

- 环境变量只在当前终端生效；验证下载成功后确认 `package-lock.json` 未被修改。仍失败时检查代理与证书，**不要**关闭 SSL 校验、不要手工改 lock 中的 integrity。
- 若 `ELECTRON_MIRROR` 指向其他源，须保证 `checksums.json` 校验通过（`@electron/get` 会校验 SHA-256）。

### 9.7 winCodeSign 符号链接失败

- **现象**：electron-builder 报 `Cannot create symbolic link`、`winCodeSign` 解压失败（EPERM）。
- **原因**：Windows 未开启开发者模式/当前用户无创建符号链接权限；winCodeSign 包内含 macOS 符号链接（基线 §11）。
- **处理（首选基线方案）**：设置 → 系统 → 开发者选项 → 开启"开发人员模式"后重试（通常需管理员权限，可能需重启）。备选：`--config.win.signAndEditExecutable=false` 跳过签名与可执行文件编辑，但会失去图标/版本资源，仅用于本地验证并在交付记录里说明（基线 §11）。不要把压缩包强行解压到系统目录规避权限。
- **验证**：`npm run build:installer` 成功产出 `dist\InterviewCopilot-0.1.0-x64-setup.exe`。

### 9.8 jlink 失败

- **现象**：`Error: Module java.xxx not found`；提示找不到 `jlink`；`build\jre` 不完整。
- **原因**：`JAVA_HOME` 指向 JRE 或无 jmods 的 JDK；路径未加引号；模块列表与运行时依赖不匹配。
- **处理**：使用 Temurin 21 完整 JDK；确认 `"$env:JAVA_HOME\bin\jlink.exe" --version` 与 `"$env:JAVA_HOME\jmods"` 存在；`build:jre` 使用基线模块列表 `java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss`，参数 `--strip-debug --no-header-files --no-man-pages --compress=2`。若仍失败，按基线回退为复制完整 JRE 并在 DEPLOYMENT/本文记录（安装包体积上升），不得静默忽略。
- **验证**：`build\jre\bin\java.exe -jar apps\server\target\interview-copilot-server-0.1.0.jar` 能启动且 `/api/v1/health` 200（TASK-012 验证项）。

### 9.9 Windows 防火墙提示

- **现象**：首次启动时弹出"是否允许 Java 访问网络"。
- **原因**：Java 绑定监听 socket 触发防火墙询问。基线只绑定 `127.0.0.1`（`server.address=127.0.0.1`）。
- **处理**：选择"取消/不允许公用网络"通常不影响本机回环访问（设计补充）；**不要**为了让提示消失改成绑定 `0.0.0.0`，也不要创建入站放行规则；若误建规则，删除并恢复默认。无管理员权限时不要强求点"允许"。
- **验证**：本机可访问 `127.0.0.1`；局域网其他机器无法访问该端口。

### 9.10 DPI 缩放导致的模糊/错位

- **现象**：125%/150% 缩放下文字或图标发虚、悬浮窗尺寸/位置异常、鼠标点击偏移。
- **原因**：多显示器混合 DPI、按物理像素写死尺寸、DevTools 缩放未复位、驱动问题。
- **处理**：检查 Windows 显示缩放设置；Electron 默认开启高 DPI 支持，页面布局尽量用相对单位与 CSS 变量，不要写死像素窗口内尺寸（设计补充）；悬浮窗几何由 `window-state.json` 持久化（ADR-012），必要时退出应用后删除该文件重置（只丢窗口位置）；更新显卡驱动；记录缩放比例与分辨率反馈给悬浮窗任务（TASK-043）。
- **验证**：100%/125%/150% 下主窗口 1280×820（最小 1024×680）布局正常，悬浮窗可正常拖拽缩放。

### 9.11 路径含中文 / 空格

- **现象**：npm/mvn/jlink/NSIS 报路径解析错误、参数被截断、找不到文件。
- **原因**：工具链对非 ASCII 路径支持不一致；命令行未加引号；OneDrive 同步重定向文件。
- **处理**：仓库固定在 `C:\Users\Lenovo\Desktop\ms`（无中文）；仓库路径含空格时所有脚本与命令必须引号；`JAVA_HOME` 本身含空格，必须始终引号；不要把仓库移到用户中文目录、OneDrive 或网络盘；PowerShell 执行策略不足导致的 `npm` 失败见 §2 步骤 0 与 §11 E16（无法改策略时统一用 `npm.cmd`）。
- **验证**：`check:env` 路径项 PASS；`npm run dev`、`npm run build:installer` 正常。

### 9.12 其他高频现象

- **第二次启动直接退出**：单实例锁生效，属预期（基线 §4），不是 bug。
- **改 main/preload 不生效**：electron-vite 需重启主进程；改 renderer 才是 HMR。
- **杀毒软件占用 `node_modules`**：将仓库目录加入杀毒白名单（设计补充），否则 install/rename 可能 EPERM。
- **超长路径**：若构建报路径过长，启用 Windows 长路径支持（注册表 `LongPathsEnabled=1`，需管理员）或缩短上层目录（设计补充）。
- **托盘/快捷键无响应**：检查是否被其他软件占用（快捷键冲突由 `icp:shortcut:update` 返回 `conflict`），见 ELECTRON.md。

### 9.13 `ELECTRON_RUN_AS_NODE` 导致 Electron 不显示窗口

- **现象**：`electron --version` 输出的是 **Node 版本**（如 `v24.22.3`）而不是 `v45.5.0`；启动 Electron 应用没有窗口、进程秒退；`electron-vite dev` 卡住或报错。
- **原因**：环境中预设了 `ELECTRON_RUN_AS_NODE=1`（部分 IDE/终端/harness 会注入），此时 Electron 二进制以**纯 Node 模式**运行，不加载 Chromium 与主进程窗口逻辑。**本开发机即存在该预设**（TASK-005 实测）。
- **处理**：

```powershell
# 查看是否被设置
Get-ChildItem Env: | Where-Object { $_.Name -match 'ELECTRON' }

# 当前终端清除（推荐写入启动脚本或 IDE 运行配置）
Remove-Item Env:ELECTRON_RUN_AS_NODE -ErrorAction SilentlyContinue

# 验证：应输出 v45.5.0 而非 Node 版本
node_modules\.bin\electron.cmd --version
```

- **注意**：不要在系统级永久删除该变量（可能有其他工具依赖）；只在启动本项目的终端/运行配置中清除。TASK-009 起的 `dev` 脚本应在 spawn Electron 前显式剔除该变量。

---

## 10. 测试命令与本地质量门禁

> 测试策略、用例编号（UT/IT/E2E-xxx）、覆盖率目标与验收矩阵以 `TEST-PLAN.md` 为准；本节只给开发者日常要用的命令与门禁。

### 10.1 测试分层与命令

| 层 | 范围 | 工具 | 命令 | 通过标准 |
|---|---|---|---|---|
| 单元测试（后端） | Service、工具类、适配器解析、错误码 | JUnit 5.12.2 + Mockito 5.17.0 | `npm run test:server` | 全部通过，新增逻辑有断言 |
| 单元测试（前端） | services/composables/stores/组件 | Vitest 5.1.2 + @vue/test-utils 2.6.0 + jsdom 31.0.1 | `npm run test:desktop` | 全部通过；sse-parser/markdown 安全用例覆盖 |
| 集成测试（后端） | Controller→Service→Mapper→SQLite、Flyway、令牌过滤、AI 桩 | Spring Boot Test + 临时 SQLite + `com.sun.net.httpserver.HttpServer` | `npm run test:server`（同命令内含） | 迁移从零可跑、SSE 协议、异常码正确 |
| E2E（桌面） | 启动→健康→问答流式→历史→退出 | Playwright 1.65.1 | `npm run test:e2e`（设计补充，TASK-042 落地） | 关键链路通过，无残留进程 |
| 冒烟（打包后） | 安装→启动→/health→退出 | `scripts/smoke.ps1`（TASK-013） | 按脚本说明执行 | 基线 §11 验收冒烟项通过 |

### 10.2 本地质量门禁

- **提交前（每次 commit）**：`npm run lint` 0 error；按改动范围跑 `npm run test:desktop` 或 `npm run test:server`。
- **推送前（每个 PR）**：`npm run verify`（lint + test + `build`，见 §4）必须通过；涉及打包配置/资源时补跑 `npm run build:installer`。
- **合并前**：PR 审查清单（§7.7）全过；CI/本地 `verify` 结果可追溯；影响 E2E 的改动需附 E2E 结果。
- **发布前**：`npm run build:installer` + 冒烟脚本 + TEST-PLAN 验收清单；版本三处一致。
- **依赖/版本变更**：必须 ADR + 基线登记，并重跑全量验证。

### 10.3 覆盖率

- 后端由 `jacoco-maven-plugin` 0.8.16 采集，目标阈值以 TEST-PLAN.md 为准，本文不另立数字。
- 前端重点覆盖 `services/sse-parser.ts`、`composables/useSseChat.ts`、`composables/useMarkdown.ts` 与错误码映射；组件测试以交互与安全断言为主。

### 10.4 测试红线

- 禁止 `skip`/注释测试、禁止伪造"已通过"结论、禁止提交失败的构建。
- 修 bug 必须带回归测试（设计补充）；测试用 `wait-on`/健康轮询，禁止用固定 `sleep` 掩盖竞态。
- 不得把真实 AI 供应商 Key 写进测试；AI 调用一律走本地桩（`HttpServer`）。

---

## 11. 环境自检脚本 `check-env.ps1`

`scripts/check-env.ps1`（TASK-004）由根脚本 `npm run check:env` 调起，属于只读检查：不修改系统、不安装依赖、不联网写数据，正常情况下 30 秒内完成。输出逐项 `[PASS]` / `[WARN]` / `[FAIL]`，末尾汇总；**退出码 0** 表示无 FAIL（允许 WARN），**退出码 1** 表示存在 FAIL。

### 11.1 检查项（设计补充：具体实现以 TASK-004 定稿为准）

| ID | 检查内容 | 通过标准 | 级别 |
|---|---|---|---|
| E01 | 操作系统 | Windows 11 x64（实测 10.0.26300） | FAIL 非 Windows/非 64 位 |
| E02 | PowerShell | ≥ 5.1（实测 5.1.26100） | FAIL 过低 |
| E03 | Node.js | v24.18.0（或 major=24） | FAIL 不符 |
| E04 | npm | 11.16.0（或 ≥11） | FAIL 不符 |
| E05 | pnpm | 不使用 pnpm；检测到 pnpm 仅提示 | WARN |
| E06 | JDK | `java -version` 为 21.0.12.1；`JAVA_HOME` 有效 | FAIL |
| E07 | jmods | `$JAVA_HOME\jmods` 存在（jlink 前提） | FAIL |
| E08 | Maven Wrapper | `apps/server/mvnw.cmd` 存在（或本机 Maven 3.10.0） | FAIL |
| E09 | Git | ≥2.53 且已配置 `user.name`/`user.email` | FAIL |
| E10 | VS Build Tools | 无 cl.exe 为正常（预期不安装） | 存在时 WARN |
| E11 | 磁盘空间 | 仓库所在盘 ≥10 GB 可用（WARN <10 GB，FAIL <3 GB；基线实测 43 GB） | FAIL/WARN |
| E12 | 网络 | 443 可达 `registry.npmjs.org` 与 `repo.maven.apache.org`（两处均不可达才 FAIL） | FAIL/WARN |
| E13 | 端口 | 18765 未被监听（占用仅提示，因会自动回退） | WARN |
| E14 | 仓库路径 | 不含中文/空格 | WARN |
| E15 | 全局环境变量 | 未残留冲突的 `ICP_PORT` / `ICP_DATA_DIR` 等覆盖 | WARN |
| E16 | PowerShell 执行策略 | 当前用户策略为 `RemoteSigned`/`Unrestricted`/`Bypass`（可执行本地脚本）；`Restricted` 时提示改用 `npm.cmd` | WARN（受限环境用 `npm.cmd` 可继续） |

### 11.2 输出与退出码

```text
[PASS] E01 OS               Windows 11 10.0.26300 x64
[PASS] E03 Node.js          v24.18.0
[PASS] E16 ExecPolicy       RemoteSigned
...
[WARN] E13 Port 18765       already in use, fallback 18766-18774 will be used
Summary: 15 PASS / 1 WARN / 0 FAIL  (exit 0)
```

### 11.3 失败处理

- `[FAIL]`：按提示修复后重跑，**不得**在 FAIL 状态下继续开发或提交。
- `[WARN]`：可继续，但需理解影响（如端口占用会自动回退、磁盘不足需清理）。
- 脚本失败不等于环境不可用；区分"脚本缺陷"（报 TASK-004）与"环境缺陷"。
- 新增开发依赖/工具（版本升级、路径变化）时，同步更新检查项、本文 §1/§11 与 TASK-PLAN。

---

## 12. 新人 30 分钟上手清单

目标：30 分钟内完成环境确认、代码拉取、依赖安装、开发启动与规范认知，能独立领走一个 Sprint 0 任务。

| 时间 | 动作 | 命令 / 位置 | 完成标志 | ✅ |
|---|---|---|---|---|
| 0–3 min | 读产品边界与实测环境 | 基线 §0、§1；本文 §1 | 知道允许/禁止的功能红线；知道本机环境基线 | [ ] |
| 3–6 min | 环境自检 | `npm run check:env`（TASK-004 后） | 0 FAIL；WARN 已知其含义 | [ ] |
| 6–9 min | 核对工具链版本 | `node -v`、`npm -v`、`java -version`、`git --version` | 24.18.0 / 11.16.0 / 21.0.12.1 / 2.53+ | [ ] |
| 9–13 min | 认识仓库结构 | 本文 §3；基线 §3 | 能说出 `apps/desktop`、`apps/server`、`packages/shared`、`scripts` 的职责 | [ ] |
| 13–16 min | 安装依赖 | 根目录 `npm install` | 成功且无 node-gyp 编译；lock 未变 | [ ] |
| 16–18 min | 读脚本清单 | 本文 §4；根 `package.json` | 知道 `dev`/`build`/`test`/`lint`/`verify` 各做什么 | [ ] |
| 18–21 min | 读开发规范 | 本文 §7；`TASK-PLAN.md` Sprint 0 | 知道分支命名、提交格式、PR 清单、DoD | [ ] |
| 21–25 min | 启动开发 | `npm run dev` | 主窗口出现；`/api/v1/health` UP；`%APPDATA%\InterviewCopilot-dev` 生成 | [ ] |
| 25–27 min | 跑一次质量门禁 | `npm run lint` + `npm run test:desktop`（或 `test:server`） | 通过；知道失败怎么排查 | [ ] |
| 27–29 min | 读测试计划 | `TEST-PLAN.md` 测试分层与用例编号 | 知道自测该写哪类测试、命令是什么 | [ ] |
| 29–30 min | 建分支领取任务 | `git switch -c feat/TASK-xxx-描述`；TASK-PLAN 认领 | 分支已建、任务状态 IN_PROGRESS | [ ] |

**当天完成（追加）**：提交第一个 PR（只做小改动，如修文档错字/补一个单测）→ 走完 §7.7 审查清单 → 体验一次代码审查闭环；遇到卡点按 §9 自查后带日志与命令找 Lead/对应模块负责人。

---

### 附：本文设计补充与待定项索引（便于评审跟踪）

| 补充项 | 位置 | 待定稿任务 |
|---|---|---|
| 根脚本 `dev` 的 Maven 调用细节、`verify` 具体步骤（组合语义已由 ADR-020 固定） | §2、§4 | TASK-003 / TASK-013 |
| `test:e2e`、`format` 两个根脚本 | §4 | TASK-042 / TASK-002 |
| JDWP 5005 调试方式与 `ICP_JAVA_OPTS` 兜底 | §5.7 | TASK-011（必要时 ADR） |
| `TraceIdFilter` 是否回写 `X-Trace-Id` 响应头 | §5.5 | TASK-006 |
| 日志 pattern、滚动与保留策略 | §5.6 | TASK-006 |
| Element Plus 自动导入插件版本、`components.d.ts` 是否提交 | §6.6 | TASK-009 |
| preload 方法命名（`domain.action` 映射）与事件退订返回值 | §6.3 | TASK-009 |
| Markdown 白名单细节、主题切换实现 | §6.8、§6.7 | TASK-010 / TASK-030+ |
| `check-env.ps1` 检查项（含 E16 执行策略）、磁盘/网络阈值、输出格式 | §11 | TASK-004 |
| 依赖镜像环境变量（Electron/NSIS） | §9.6 | TASK-012（DEPLOYMENT 同步） |

---

## 验收自检清单

> 本清单用于本文的自检与评审；打勾表示已核对，不代表"已运行验证"。

- [ ] 文档头包含版本、日期、状态、维护人、关联文档与事实来源声明；
- [ ] 实测环境表与基线 §1 逐项一致（Win11 10.0.26300、Temurin 21.0.12.1、Maven 3.10.0、Node 24.18.0、npm 11.16.0、Git 2.53.0、pnpm 未安装、无 VS Build Tools、磁盘 C 43 GB / D 198 GB）；
- [ ] 版本矩阵与基线 §2 一致（Electron 45.5.0、electron-vite 6.0.0、Vue 3.5.46、Tailwind 3.4.19、TS 5.9.3、ESLint 9.39.5、Boot 3.5.16、MyBatis 3.0.5、Flyway 11.7.2、JNA 5.19.1 等）；
- [ ] 仓库结构与基线 §3 一致（含 `apps/desktop`、`apps/server`、`packages/shared`、`scripts`、`docs`、`dist`，以及后端包结构）；
- [ ] 启动方式/端口 18765 + 18766–18774 回退、32B 令牌、`ICP_*` 环境变量、数据目录与退出顺序与基线 §4 一致；
- [ ] 根脚本名与基线 §11 一致；`test:e2e`、`format` 及 `build` 组合等扩展已明确标注"设计补充"；
- [ ] 任务流程与基线 §12 一致（`TASK-001` 起三位递增、Sprint 0 = TASK-001..014、字段固定、状态流转）；
- [ ] 覆盖环境要求、首次搭建（git init/克隆、`npm install`、`mvnw`、`check:env`、`dev`、`build`/`build:installer`）、目录说明、脚本全表、后端、前端、代码规范、工作流、调试与 Windows 常见问题、测试门禁、`check-env.ps1`、30 分钟上手清单共 12 部分；
- [ ] Windows 常见问题覆盖 10 项以上（Node、Java/JAVA_HOME、端口、SQLite 锁、Credential Manager、Electron 下载、winCodeSign、jlink、防火墙、DPI、中文/空格路径）；
- [ ] 未虚构"已运行/已验证"的结论，全部命令以"预期/应该如何"表述；
- [ ] 未与基线冲突：技术栈、版本、端口、路径、错误码、IPC/SSE 契约均引用基线；
- [ ] 所有基线未覆盖内容均以 `> 设计补充：` 标注，且不涉及产品红线功能；
- [ ] 测试与门禁引用 TEST-PLAN.md，工作流引用 TASK-PLAN.md，不重复其内容；
- [ ] 未创建或修改除 `docs/DEVELOPMENT.md` 以外的任何文件；
- [ ] 行数 ≥450，中文表述，表格/代码块/命令可直接照做。

