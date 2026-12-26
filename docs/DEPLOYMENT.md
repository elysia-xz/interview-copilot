# Interview Copilot 发布与部署手册（DEPLOYMENT）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


> **版本**：v0.1.0
> **日期**：2026-11-30
> **状态**：评审中（构建脚本与 `electron-builder` 配置细节随 TASK-012 定稿；本文描述目标流程，不代表已执行）
> **维护人**：技术负责人（Lead）
> **读者**：负责打包与发版的工程师、验收人、内网分发与支持人员，以及向用户提供安装指引的支持同事
> **事实来源**：`docs/_design-baseline.md`（内部单一事实来源，下称"基线"）。本文与基线冲突时以基线为准；确需偏离必须先在基线 §14 登记 ADR 并同步本文。
> **关联文档**：`README.md`（快速启动）、`docs/DEVELOPMENT.md`（开发环境与脚本）、`docs/TEST-PLAN.md`（测试与验收用例）、`docs/ELECTRON.md`（进程模型与 `electron-builder.yml` 示例）、`docs/SECURITY.md`（安全与供应链）、`docs/ARCHITECTURE.md`（运行拓扑）、`docs/API.md`（`/health` 与 `/admin/shutdown`）、`docs/DATABASE.md`（Flyway 与备份）、`CHANGELOG.md`（版本记录）。
> **记号**：`> 设计补充：` 表示基线未逐字规定、本文为实现与发布需要给出的设计建议；最终形态以对应 TASK 的实现与评审结论为准。本文**不**声称任何构建、安装、发布动作已经在目标仓库或发布机上执行过；文中所有"预期"均为验收判据，不是既有结果。
> **当前仓库状态（基线 §1）**：`C:\Users\Lenovo\Desktop\ms` 目前除 `docs/` 外为空——无 Git 仓库、无 `package.json`/`pom.xml`/`scripts/`。因此 §4 的命令在 TASK-001～TASK-012 落地前会因缺少文件而失败，这是**预期状态**，不是环境或文档错误。

---

## 0. 关键事实速览

| 项 | 值 | 来源 |
|---|---|---|
| 应用 ID（appId） | `com.interviewcopilot.desktop` | 基线 §11 |
| 产品名（productName） | `Interview Copilot` | 基线 §11 |
| 版本号 | `0.1.0` | 基线 §11 |
| 安装包文件名模式 | `InterviewCopilot-${version}-${arch}-setup.${ext}` | 基线 §11 |
| 0.1.0 实际文件名 | `InterviewCopilot-0.1.0-x64-setup.exe` | 基线 §11 推导 |
| 安装包输出目录 | 仓库根 `dist/` | 基线 §11 / ELECTRON.md §14.1 |
| 目标平台 | Windows x64（实测 Windows 11 专业版 10.0.26300） | 基线 §1 |
| 安装方式 | 按用户安装（`perMachine=false`），无需管理员权限 | 基线 §11 |
| 默认安装目录 | `%LOCALAPPDATA%\Programs\Interview Copilot` | ELECTRON.md §14.1 |
| 数据目录 | `%APPDATA%\InterviewCopilot` | 基线 §4 |
| 本地服务 | `127.0.0.1:18765`，占用时依次回退 18766–18774 | 基线 §4 |
| 内置 JRE | `build/jre`（jlink 裁剪，Temurin 21 jmods） | 基线 §11 / ADR-010 |
| 代码签名 | 不签名（ADR-011），SmartScreen 提示属预期 | 基线 §9.9 / §11 |
| 自动更新 | 无（V0.1 非目标） | 基线 §0 |
| 卸载数据策略 | 保留（`deleteAppDataOnUninstall=false`） | 基线 §9.10 / §11 |

> 说明：上表是发布口径的"一屏可核对"摘要；任何一项在下文有更详细的约束与判定标准，冲突时以基线与本文正文为准。

---

## 1. 发布目标与交付物

### 1.1 发布目标（V0.1）

V0.1 的发布目标是交付**一个可在 Windows x64 上按用户安装、双击即用、无需用户自行安装 Java 的桌面安装包**。为达成"无需预装 Java"，安装包内必须自带裁剪后的 JRE、后端 Spring Boot fat jar 与 Electron 主进程/预加载/渲染层资源；安装完成后用户从桌面或开始菜单快捷方式启动，主进程以子进程方式拉起内置 `java.exe -jar app.jar`，仅监听 `127.0.0.1`。

V0.1 发布必须同时满足以下"硬条件"，缺一不发布：

1. 安装包名为 `InterviewCopilot-0.1.0-x64-setup.exe`，位于仓库根 `dist/`，版本号三处一致（§2.2）；
2. 安装包内置 jlink 裁剪 JRE，且"用内置 java 启动 jar 并访问 `/health`"验证通过（§5.5）；
3. 安装 → 启动 → 主窗口 → `/health` UP → 数据库迁移成功 → 配置供应商 Key → 提问流式回答 → 历史持久化 → 悬浮窗/快捷键 → 退出无残留进程的冒烟链路全部通过（§9.3）；
4. 发布记录（版本号、git commit、构建号、安装包 SHA-256、JRE 构建方式）回填完整（§2.4、§11.4）；
5. 产品边界不被触碰：不隐藏 AI 使用痕迹、不规避监考、不对抗录屏/共享、不隐蔽截屏/OCR、不注入其他进程（基线 §0）。

> 设计补充：发布"通过"的判定坚持**可复现**——同一 git commit + 同一锁文件 + 同一构建机镜像，重跑流水线应能产出功能一致的安装包；字节级不一致允许（未签名、无时间戳），但功能与冒烟结果必须一致。

### 1.2 交付物清单

| 交付物 | 产出位置 | 说明 | 是否随安装包 | 校验方式 |
|---|---|---|---|---|
| NSIS 安装包（主交付物） | `dist\InterviewCopilot-0.1.0-x64-setup.exe` | 用户实际下载/分发的文件，内置 jar + JRE + Electron 资源 | — | SHA-256 |
| 后端 fat jar | `apps\server\target\interview-copilot-server-0.1.0.jar` | 安装包 `resources\server\app.jar` 的来源；排障与本地验证用 | 是（重命名为 `app.jar`） | SHA-256 |
| 内置 JRE | `build\jre`（构建中间产物）；可选归档 `dist\jre-21.0.12.1-win-x64.zip` | jlink 裁剪运行时；安装包 `resources\runtime\**` 的来源 | 是（`runtime/**`） | SHA-256（归档 zip） |
| 校验清单 | `dist\SHA256SUMS.txt` | 安装包/jar/可选 JRE 归档的 SHA-256 清单（设计补充交付形式） | 否（单独分发） | 人工核对 |
| 构建信息 | `dist\BUILD-INFO.txt` | 版本、commit、构建号、构建时间、JRE 模式、产物哈希（设计补充） | 否 | 人工核对 |
| CHANGELOG | 仓库根 `CHANGELOG.md` | Keep a Changelog 格式，本次版本条目 | 否 | 评审 |
| 文档集 | `docs\*.md`（12 份交付文档，含本文件） | 与本次版本一致、版本头同步（§9.4） | 否 | 评审 |
| 发布记录 | 本文 §11.4 版本历史表 | 版本/日期/commit/哈希/状态 | 否 | 人工核对 |

> 设计补充：`dist/` 属于 `.gitignore`（基线 §3），安装包不进入 Git 历史；分发以文件服务器/内网制品库的归档为准。是否需要额外交付"便携 ZIP 版"未列入 V0.1 交付物，若确有需求须新增 ADR 后再补。

### 1.3 明确不做的事（V0.1 发布非目标）

- **不签名**：不申请/不使用代码签名证书，不引入签名脚本与证书管理（ADR-011）；
- **不做自动更新**：不配置 `publish`，不生成自动更新元数据，不内置 updater（基线 §0/§9.10）；
- **不发布 macOS/Linux 产物**：V0.1 仅 Windows x64（基线 §0）；
- **不发布 MSI / 商店包 / 绿色便携版**：仅 NSIS 安装包（基线 §11）；
- **不发布后端独立部署形态**：后端只作为桌面应用子进程运行，不提供服务器部署/容器镜像（基线 §4）；
- **不做安装包内的"隐藏/规避"能力**：不得包含任何使窗口对录屏/共享不可见、隐藏进程、伪装标题的功能（产品红线，基线 §0）。

---

## 2. 版本策略

### 2.1 版本号定义

V0.1 的版本号固定为 **`0.1.0`**（基线 §11）。语义约定：

- `0.y.z`：V0.x 阶段，API/数据库/界面均可能演进；
- 首位 `0` 表示尚未发布 1.0，不承诺向后兼容；
- V0.1 阶段发布版本固定为 `0.1.0`；若需补丁则发布 `0.1.1` 及以上，不改变 `0.1.0` 的语义范围（超出范围的功能进入后续 Sprint，见 TASK-PLAN.md）。

### 2.2 三处版本号必须一致

打包前必须核对以下**三处**版本号完全一致（基线 §11），任何一处不一致都会导致产物版本错误或构建失败：

| # | 文件 | 字段 | 目标值 |
|---|---|---|---|
| 1 | 仓库根 `package.json` | `"version"` | `0.1.0` |
| 2 | `apps/desktop/package.json` | `"version"` | `0.1.0` |
| 3 | `apps/server/pom.xml` | 项目 `<version>`（artifactId `interview-copilot-server` 对应的版本元素） | `0.1.0` |

核对命令（PowerShell，在仓库根执行）：

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
"root           : " + (Get-Content .\package.json -Raw | ConvertFrom-Json).version
"desktop        : " + (Get-Content .\apps\desktop\package.json -Raw | ConvertFrom-Json).version
[xml]$pom = Get-Content .\apps\server\pom.xml -Raw
"server(pom)    : " + $pom.project.version
# 预期三行均为 0.1.0；任一不符即停止打包，先对齐再重跑流水线
```

要点：

- `apps/server/pom.xml` 中 `<parent>` 的 `<version>3.5.16</version>` 属于 Spring Boot BOM 版本，**不是**应用版本，核对时不要看错元素；
- 三处一致后，产物文件名才会是 `InterviewCopilot-0.1.0-x64-setup.exe`、jar 才会是 `interview-copilot-server-0.1.0.jar`；
- 版本号变更属于发布动作，必须同步 `CHANGELOG.md` 并打对应 git tag（§9.6）。

### 2.3 版本号在产物中的体现

| 位置 | 版本来源 | 说明 |
|---|---|---|
| 安装包文件名 | `artifactName` 中的 `${version}` | `InterviewCopilot-0.1.0-x64-setup.exe` |
| 后端 jar 文件名 | `pom.xml` 项目版本 | `interview-copilot-server-0.1.0.jar` |
| 应用内"关于"页 | `icp:app:get-info` 返回的 `version` | 与构建版本一致（IPC 契约见 ELECTRON.md） |
| exe 文件属性/图标资源 | electron-builder 由 `version` + `win.icon` 写入 | 若使用 `signAndEditExecutable=false` 兜底，图标/版本资源可能缺失（§7.5） |
| 数据/日志 | 不写入版本号 | 版本靠发布记录与安装包名区分 |

> 设计补充：构建号（§2.4）不写入 exe 文件版本资源，避免与 `0.1.0` 语义版本混杂；构建号只出现在 `BUILD-INFO.txt`、发布记录与构建日志中。

### 2.4 构建号与 git commit 记录方式

为让每个安装包都能回溯到源码，发布记录必须包含构建号与 git commit（设计补充；基线只要求版本号三处一致，未规定构建号格式）：

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
$commit     = git rev-parse HEAD
$commitShort = git rev-parse --short HEAD
$buildNumber = git rev-list --count HEAD        # 单调递增的提交计数，作为构建号
$buildTime   = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ssZ')
Write-Host "build=#$buildNumber commit=$commitShort time=$buildTime"
```

记录规则：

1. **构建号** = `git rev-list --count HEAD`（当前分支提交总数），从 1 起单调递增；同一次提交重复构建时构建号相同，用"构建时间 + SHA-256"区分不同产物；
2. **git commit** 必须记录完整 40 位 SHA，并确认打包时工作区干净（`git status --porcelain` 为空）；含未提交改动时打出的包**不得**作为发布包；
3. 发布记录表（§11.4）与 `dist\BUILD-INFO.txt`（设计补充）同时登记：`version`、`commit`、`buildNumber`、`buildTime`、`jreMode`（`jlink` 或 `full-fallback`）、安装包 SHA-256；
4. 构建号与 commit 只用于追溯，不参与版本比较；V0.1 无自动更新，不做"按构建号检查更新"。

`dist\BUILD-INFO.txt` 建议内容（设计补充，格式可由 TASK-012 定稿）：

```text
product=Interview Copilot
version=0.1.0
commit=<40 位 SHA>
commitShort=<7 位 SHA>
buildNumber=<提交计数>
buildTime=<2026-11-30T02:00:00Z>
node=24.18.0
npm=11.16.0
jdk=Temurin-21.0.12.1
jreMode=jlink
electronBuilder=26.18.0
installer=InterviewCopilot-0.1.0-x64-setup.exe
installerSha256=<64 个十六进制字符（32B），小写>
```

### 2.5 CHANGELOG 规范

`CHANGELOG.md` 位于仓库根，遵循 **Keep a Changelog**（基线 §11），必须包含：

- 顶部说明遵循 Keep a Changelog 与语义化版本；
- `## [0.1.0] - 2026-11-30`（日期以实际发布日回填）小节；
- 分类使用 `Added` / `Changed` / `Fixed` / `Removed` / `Security`，只写用户可感知的变化；
- 不得写入"已发布"以外的虚假内容；发布前若版本日期未定，写"待发布"并在打包记录中回填；
- 后续版本（0.1.x）在文件顶部追加新小节，不修改已发布版本条目。

> 设计补充：CHANGELOG 的条目应与 PR/任务编号（`TASK-xxx`）可对应，便于发布说明生成；不要求在 CHANGELOG 中记录 SHA-256（哈希记录在发布记录与 `SHA256SUMS.txt`）。

### 2.6 后续版本与补丁策略

- **0.1.x 补丁**：只修缺陷/安全问题/打包问题，不新增功能；不新增数据库迁移（除非修复性迁移且经评审），避免回滚复杂度；
- **0.2.0**：AI 模拟面试等新功能，按 TASK-PLAN 后续 Sprint 排期，届时重新走本文流水线与检查单；
- 任何版本升级都**不得**改变 `appId`、`productName`、数据目录路径与 `artifactName` 模式，否则会被视为新产品，导致升级不覆盖、数据不延续。

---

## 3. 构建环境与前置检查

### 3.1 构建机要求

构建机基线（基线 §1，2026-11-30 实测结论）：

| 项 | 要求 | 说明 |
|---|---|---|
| OS | Windows 11 专业版 10.0.26300，64 位 | 本机实测；V0.1 只构建 Windows x64 产物 |
| PowerShell | 5.1.26100 | 脚本使用 pwsh/cmd 兼容语法 |
| JDK | Temurin **完整 JDK** 21.0.12.1 LTS（含 `jmods`） | `jlink` 必需；`JAVA_HOME` 指向 `C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\` |
| Maven | 3.10.0：`mvn.cmd` 在 PATH **或** 使用仓库提交的 Maven Wrapper 3.10.0（二选一） | 不要求全局安装 Maven；发布命令以基线 §11 为准（含 `-f apps/server/pom.xml`，见 §4.4） |
| PowerShell 执行策略 | `CurrentUser` 为 `RemoteSigned`，或全程使用 `npm.cmd` | PS 5.1 默认 Restricted 会导致 `npm.ps1` 无法加载（见 §3.2） |
| Node.js | v24.18.0 | Vite 8 要求 ≥22.12 |
| npm | 11.16.0 | 使用 npm workspaces（ADR-001），**不使用 pnpm** |
| Git | 2.53.0.windows.3，已配置 `user.name`/`user.email` | 打 tag 与记录 commit 需要 |
| VS Build Tools / Windows SDK | 不需要 | 禁止引入需本地编译的原生模块；打包不需要 `cl.exe` |
| 磁盘 | 仓库所在盘建议 ≥10 GB 可用（基线实测 C: 43 GB） | Electron + JRE + NSIS 预计占用 3–5 GB |
| 网络 | 可访问 `registry.npmjs.org`、`repo.maven.apache.org`，可下载 Electron/NSIS/winCodeSign 二进制 | 首次构建需要；代理只改下载源，不改锁版 |

> 设计补充：构建机应固定同一套工具链版本，并把构建机环境纳入"发布记录"（至少记录 OS 版本、Node/npm/JDK/Maven 版本、`electron-builder` 版本）。构建机变更后首个产物需重新走完整检查单。

### 3.2 构建前置检查清单（全部满足再开始）

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms

# 0) PowerShell 执行策略（PS 5.1 默认 Restricted 会禁止加载 npm.ps1）
Get-ExecutionPolicy -List
# 若 CurrentUser 为 Undefined/Restricted，先设为 RemoteSigned（仅当前用户，无需管理员）：
Set-ExecutionPolicy -Scope CurrentUser RemoteSigned -Force
# 也可不改策略，全程把 npm 写成 npm.cmd（见本节末说明）

# 1) 工作区干净、分支正确
git status --porcelain          # 预期：无输出
git rev-parse --abbrev-ref HEAD # 预期：main（或发布分支）

# 2) 工具链版本
node -v                         # 预期 v24.18.0
npm.cmd -v                      # 预期 11.16.0（PS 5.1 下统一用 npm.cmd）
java -version                   # 预期 21.0.12.1（Temurin）
"$env:JAVA_HOME\bin\jlink.exe" --version   # 预期可执行（证明有 jmods）
Test-Path "$env:JAVA_HOME\jmods"           # 预期 True
mvn.cmd -v                      # 预期 3.10.0；或改用 .\apps\server\mvnw.cmd -v（§4.4 二选一）

# 3) 锁文件存在且与 package.json 同步
Test-Path .\package-lock.json   # 预期 True

# 4) 版本三处一致（§2.2 命令）

# 5) 无残留进程占用构建产物
Get-Process -Name electron, java -ErrorAction SilentlyContinue
# 预期：无输出；若有，先正常退出应用再重试

# 6) 磁盘空间
Get-PSDrive C | Select-Object Used,Free

# 7) 发布产物目录已清空（ADR-020：build:installer 执行前必须清理）
$stale = @('.\apps\server\target', '.\build', '.\dist', '.\apps\desktop\out') | Where-Object { Test-Path $_ }
if ($stale) { "需清理: $($stale -join ', ')（见 §4.2 步骤 0）" } else { "产物目录已清空" }
```

通过标准：以上全部符合预期；`npm run check:env`（TASK-004 后）0 FAIL。任一 FAIL 时不得通过"跳过检查/改锁版/关校验"绕过，先修复环境。

> 设计补充：若组织安全策略不允许修改执行策略，本文所有 `npm ...` 命令统一改写为 `npm.cmd ...`（如 `npm.cmd ci`、`npm.cmd run build:installer`），语义不变；`check-env.ps1` 建议增加执行策略检查项（TASK-004 落地，与 DEVELOPMENT.md §11 同步）。

### 3.3 构建目录与产物路径约定

| 目录 | 内容 | 是否提交 Git |
|---|---|---|
| `apps/desktop/out/` | electron-vite 产物（`main/`、`preload/`、`renderer/`） | 否（`.gitignore`） |
| `apps/server/target/` | Maven 产物（jar、classes） | 否 |
| `build/jre/` | jlink 裁剪 JRE / 完整 JRE 回退 | 否（`build/` 被忽略） |
| `dist/` | electron-builder 输出（安装包、`win-unpacked/`）及发布补充件 | 否（基线 §3） |

> 设计补充：`build/` 与 `dist/` 是构建机本地目录，不进入 Git；发布机只保留"当前版本 + 上一版本（N-1）"的制品归档，其余清理（归档策略见 §11.1）。

---

## 4. 构建流水线

### 4.1 流水线总览

```mermaid
flowchart LR
  A["步骤 0 清理<br/>apps/server/target/ · build/ · dist/ · apps/desktop/out/"] --> B["步骤 1 npm ci<br/>依赖锁定安装"]
  B --> C["步骤 2 build:server<br/>mvn -f apps/server/pom.xml -DskipTests package"]
  C --> D["步骤 3 build:jre<br/>jlink → build/jre"]
  D --> E["步骤 4 build<br/>electron-vite → apps/desktop/out"]
  E --> F["步骤 5 打包<br/>electron-builder --win nsis"]
  F --> G["dist/InterviewCopilot-0.1.0-x64-setup.exe"]
  G --> H["SHA-256 + BUILD-INFO"]
  H --> I["冒烟测试<br/>安装→启动→健康→问答→退出→卸载"]
  I --> J["发布记录 + git tag"]
  C -.jar 作为 extraResources 输入.-> F
  D -.JRE 作为 extraResources 输入.-> F
```

流水线顺序以基线 §11 的 **ADR-020** 组合语义为准：`build` **仅**执行 electron-vite 三端构建（main/preload/renderer），`build:installer` = `build:server` → `build:jre` → `build` → electron-builder；**jlink 只依赖 Temurin 的 jmods，不依赖后端 jar**，图中 jar 与 JRE 只作为打包前的 `extraResources` 输入。执行 `build:installer` 前必须先完成步骤 0 清理（`apps/server/target/`、`build/`、`dist/`、`apps/desktop/out/`），保证从干净产物出包（可复现）。

流水线目标：一条命令（或按本文步骤手工执行）从干净仓库产出一个**可安装、可冒烟**的安装包；任何一步失败都终止发布，不做"跳过步骤出包"。

### 4.2 步骤 0：清理

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
# ADR-020：build:installer 执行前必须清理四个产物目录，保证从干净产物出包
Remove-Item -Recurse -Force .\apps\server\target -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force .\build -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force .\dist -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force .\apps\desktop\out -ErrorAction SilentlyContinue
```

- 目的：避免旧 `target/` 中的 class/资源（含已删除的 mapper XML）被打进 fat jar，以及旧 `build/`、`dist/`、`out/` 残留进安装包（尤其切换 jlink 与完整 JRE 回退时），保证"从干净仓库出包"可复现（基线 §11 ADR-020）；
- 基线 §11 的后端权威命令为 `mvn -f apps/server/pom.xml -DskipTests package`（**不含 `clean`**），因此 `target/` 必须在本步骤先删除；本文不声称该命令会执行 `clean`；
- `npm ci` 会自行删除并重建 `node_modules`，无需手工清理；`apps/server/target` 不能交给 `npm ci`；
- 确认无 `electron.exe`/`java.exe` 残留进程，否则删除文件可能失败（`EPERM`）。

**预期**：`apps\server\target`、`build`、`dist`、`apps\desktop\out` 四个目录均不存在（`Test-Path` 均为 `False`）；无报错（目录本就不存在时 `-ErrorAction SilentlyContinue` 静默）。

### 4.3 步骤 1：安装依赖（`npm ci`）

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
npm ci
# PS 5.1 默认执行策略下改写为：npm.cmd ci（§3.2）
```

> 说明：`npm ci` 会先删除 `node_modules` 再按 lock 重装，因此不需要单独清理 `node_modules`；但**不会**清理 `apps/server/target`、`build`、`dist`、`apps/desktop/out`，这些由步骤 0 负责。

- 发布构建**必须**用 `npm ci`（基线 §9.9 供应链要求：提交 lock 文件、`npm ci` 可重现）；不要用 `npm install` 出发布包（可能改写 lock）；
- 根 `package.json` 是私有包，声明 `workspaces: ["apps/*", "packages/*"]`，在根执行一次即覆盖全部 workspace；
- **预期**：依赖安装成功、无 node-gyp 编译日志、`package-lock.json` 未被修改；
- **失败处理**：
  - `EBADENGINE` → Node 版本不符（应为 v24.18.0）；
  - `npm ci can only install packages when your package.json and package-lock.json are in sync` → lock 与 `package.json` 不一致，必须由维护者修复 lock 后重来，**禁止**临时改 lock 或改用 `npm install` 出包；
  - 下载超时/403 → 检查代理与镜像（只改下载源，见 §10.11 与 DEVELOPMENT.md §9.6）；
  - `EPERM`/文件占用 → 关闭占用 `node_modules` 的编辑器/杀软扫描后重试。

### 4.4 步骤 2：构建后端 jar（`build:server`）

基线 §11 的权威命令（**不含 `clean`**；清理已在步骤 0 完成，见 §4.2）：

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
mvn.cmd -f apps/server/pom.xml -DskipTests package
# PS 5.1 下也可写成 mvn -f apps/server/pom.xml -DskipTests package（前提：mvn.cmd 在 PATH）

# 备选：构建机无全局 Maven 时，用仓库提交的 Maven Wrapper 3.10.0（等价；在 apps/server 下执行）
# Set-Location .\apps\server
# .\mvnw.cmd -DskipTests package
```

说明：

- **二选一的前置**：`mvn.cmd -v` 可用且为 3.10.0（全局 Maven 3.10.0），**或** `apps/server/mvnw.cmd -v` 能使用 Maven 3.10.0；发布前在 §3.2 第 2 项确认。根脚本 `npm run build:server` 封装上述命令之一（封装形式以 TASK-012 定稿为准，设计补充）；
- **发布构建跳过测试**（`-DskipTests`）：测试在 CI/本地质量门禁（`npm run verify`、`npm run test:server`）执行，发布流水线不重复跑；**不得**用跳过测试掩盖失败——测试门禁未通过时禁止进入发布构建；
- **不要**在发布命令中自行追加 `clean`：基线 §11 未定义该写法，且清理职责已统一由步骤 0 承担（四个产物目录一起清空，避免只有 `target/` 被清而其余残留）；
- Maven Wrapper 3.10.0 会按 `.mvn/wrapper/maven-wrapper.properties` 下载对应 Maven 分发包；构建机无需全局 Maven；
- **预期产物**：`apps\server\target\interview-copilot-server-0.1.0.jar`（Spring Boot fat jar，文件名含版本号）；
- **验证**：

```powershell
Test-Path .\apps\server\target\interview-copilot-server-0.1.0.jar   # 预期 True
(Get-Item .\apps\server\target\interview-copilot-server-0.1.0.jar).Length
```

- **失败处理**：`BUILD FAILURE` 先看第一条错误；`JAVA_HOME` 问题、依赖下载、编译错误分别按 DEVELOPMENT.md §9.2、§9.6 与代码问题处理；jar 未生成时不得继续后续步骤。

### 4.5 步骤 3：构建内置 JRE（`build:jre`）

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
npm run build:jre
# 实际展开：scripts/build-jre.ps1 → jlink（完整命令见 §5.3）
```

- 前置：`JAVA_HOME` 指向 Temurin 完整 JDK 21，且 `$env:JAVA_HOME\jmods` 存在；
- **依赖关系**：jlink **只依赖 JDK 的 jmods，不依赖**步骤 2 的 jar（基线 §11 ADR-010）；本步骤排在 `build:server` 之后只是 ADR-020 规定的脚本串联顺序，不是数据依赖；
- **预期产物**：`build\jre\bin\java.exe`、`build\jre\lib\modules` 等（jlink 运行时镜像）；
- **验证**：`Test-Path .\build\jre\bin\java.exe` 为 True；模块完整性验证见 §5.5；
- **失败处理**：jlink 报模块找不到/JRE 缺 jmods → 按 §5.2 修复后重跑；仍失败按 §5.6 回退完整 JRE并记录，**不得静默忽略**。

### 4.6 步骤 4：构建 main / preload / renderer（`build`）

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms\apps\desktop
npx electron-vite build
```

- `electron-vite`（6.0.0）按 `electron.vite.config.ts` 同时构建三端；
- 根脚本 `npm run build` **仅**执行本步骤（基线 §11 ADR-020）：**不**构建后端 jar、**不**构建 JRE；不要把它理解为"全量生产构建"（全量组合是 `build:installer`，见 §4.9）；
- **预期产物**：
  - `apps\desktop\out\main\index.js`
  - `apps\desktop\out\preload\index.js`
  - `apps\desktop\out\renderer\index.html` 及 `assets/`（生产加载入口）
- 产物是 electron-builder `files` 的**唯一**来源（基线 §11：`files` 仅 `out/**`）；源码、`resources/`、`node_modules` 不进入 asar；
- 生产 renderer 以 `file://` 加载 `out/renderer/index.html`，CSP 与 `Origin: null` 相关逻辑见 ELECTRON.md / SECURITY.md；
- **失败处理**：TypeScript 类型错误、Vue 编译错误属代码问题，修复后重跑；产物缺失时检查 `electron.vite.config.ts` 的 build 配置。

### 4.7 步骤 5：打包 NSIS 安装包

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms\apps\desktop
npx electron-builder --win nsis
```

- 配置来源：`apps/desktop/electron-builder.yml`（完整示例见 ELECTRON.md §14.1；关键字段与基线一致性见 §6）；
- **预期产物**：
  - `dist\InterviewCopilot-0.1.0-x64-setup.exe`（主交付物）
  - `dist\win-unpacked\`（解包目录，便于不安装直接冒烟与排查）
- **前提**：步骤 2、3、4 的产物均已存在（jar、`build/jre`、`out/**`），否则 electron-builder 会因缺少 `extraResources` 源文件失败；本步骤是 ADR-020 组合链（`build:server` → `build:jre` → `build` → electron-builder）的最后一步；
- **失败处理**：
  - `winCodeSign` 下载/符号链接失败 → §7.5（首选启用 Windows 开发者模式）；
  - 找不到 jar/`runtime` → 检查 `extraResources` 源路径与产物是否存在（§6.4）；
  - 磁盘不足、文件占用、杀软拦截 → §3.1、§10.1。

> 设计补充：是否需要以管理员权限运行 electron-builder 取决于"创建符号链接"的权限；默认按用户运行，能启用开发者模式时不需要管理员。

### 4.8 产物清单与 SHA-256

| 产物 | 路径 | 来源步骤 | 预期 |
|---|---|---|---|
| 后端 jar | `apps\server\target\interview-copilot-server-0.1.0.jar` | §4.4 | 存在且可被内置 java 启动 |
| JRE | `build\jre\` | §4.5 | `bin\java.exe` 存在，`/health` 验证通过 |
| main | `apps\desktop\out\main\index.js` | §4.6 | 存在 |
| preload | `apps\desktop\out\preload\index.js` | §4.6 | 存在 |
| renderer | `apps\desktop\out\renderer\index.html` + `assets/` | §4.6 | 存在 |
| 安装包 | `dist\InterviewCopilot-0.1.0-x64-setup.exe` | §4.7 | 存在、可安装 |
| 解包目录 | `dist\win-unpacked\` | §4.7 | 便于冒烟/排障（不作为分发件） |
| 校验清单 | `dist\SHA256SUMS.txt` | 本节手工步骤 | 安装包/jar/可选 JRE 归档 |
| 构建信息 | `dist\BUILD-INFO.txt` | 本节手工步骤 | 版本/commit/构建号/时间/JRE 模式 |

生成 SHA-256 清单（设计补充：发布记录与分发需要）：

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
$installer = ".\dist\InterviewCopilot-0.1.0-x64-setup.exe"
$jar       = ".\apps\server\target\interview-copilot-server-0.1.0.jar"

# 单文件查看
Get-FileHash -Path $installer -Algorithm SHA256 | Format-List Algorithm, Hash, Path

# 生成 SHA256SUMS.txt（LF 换行；布局与 sha256sum -c 兼容：小写哈希 + 两个空格 + 文件名）
$sumLines = @(
  "{0}  {1}" -f (Get-FileHash $installer -Algorithm SHA256).Hash.ToLower(), "InterviewCopilot-0.1.0-x64-setup.exe"
  "{0}  {1}" -f (Get-FileHash $jar -Algorithm SHA256).Hash.ToLower(), "interview-copilot-server-0.1.0.jar"
)
$sumPath = Join-Path (Resolve-Path .\dist) "SHA256SUMS.txt"
[IO.File]::WriteAllText($sumPath, (($sumLines -join "`n") + "`n"))   # 显式 LF，避免 PS 5.1 输出 CRLF
Get-Content .\dist\SHA256SUMS.txt
```

> 说明：PS 5.1 的 `Set-Content` 默认写 CRLF，GNU `sha256sum -c` 会把 `\r` 计入文件名而校验失败；因此上面用 `[IO.File]::WriteAllText` 显式写 LF（设计补充）。该格式在 Git Bash/WSL/Linux 上可用 `sha256sum -c SHA256SUMS.txt`；Windows 上用下面的 PowerShell 比对。

用户侧校验（Windows，逐版本公布哈希的主防线）：
```powershell
# 1) 从清单取出安装包对应的哈希（取第一个字段）
$expected = ((Get-Content .\SHA256SUMS.txt | Where-Object { $_ -match 'InterviewCopilot-0\.1\.0-x64-setup\.exe' }) -split '\s+')[0]

# 2) 计算本地文件哈希并比对（sha256 为 64 个十六进制字符，即 32B）
$actual = (Get-FileHash .\InterviewCopilot-0.1.0-x64-setup.exe -Algorithm SHA256).Hash.ToLower()
$actual -eq $expected    # 预期 True
```

> 设计补充：可选交付的 JRE 归档（`dist\jre-21.0.12.1-win-x64.zip`）建议用 `Compress-Archive` 从 `build\jre` 生成后同样写入 `SHA256SUMS.txt`；若发布决定只交付安装包，则不需要该归档，但 §5.5 的验证记录仍必须保留。

### 4.9 根脚本与手工命令的等价关系

基线 §11 的根脚本：`check:env`、`dev`、`build`、`build:server`、`build:jre`、`build:installer`、`test`、`test:server`、`test:desktop`、`lint`、`verify`。发布相关映射如下：

| 根脚本 | 作用 | 本次发布中的位置 |
|---|---|---|
| `npm run check:env` | 环境自检（`scripts/check-env.ps1`） | §3.2 前置检查 |
| `npm run build:server` | 构建后端 jar | §4.4 |
| `npm run build:jre` | jlink 构建 `build/jre` | §4.5 |
| `npm run build` | **仅** electron-vite 三端构建（ADR-020） | §4.6 |
| `npm run build:installer` | 一次成包：`build:server` → `build:jre` → `build` → electron-builder（ADR-020） | §4.2 清理后执行；展开见下 |
| `npm run verify` | 质量门禁（lint + test + 构建） | §9.1 构建前置，未通过不得发布 |

`npm run build:installer` 的等价展开顺序（基线 §11 ADR-020；执行前必须先完成 §4.2 清理）：

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
# 步骤 0：清理（ADR-020 前置要求；四个目录一起清，见 §4.2）
Remove-Item -Recurse -Force .\apps\server\target, .\build, .\dist, .\apps\desktop\out -ErrorAction SilentlyContinue

npm ci                                        # 1. 依赖（PS 5.1 用 npm.cmd）
npm run build:server                          # 2. mvn -f apps/server/pom.xml -DskipTests package
npm run build:jre                             # 3. scripts/build-jre.ps1 → build/jre
npm run build                                 # 4. 仅 electron-vite → apps/desktop/out/**
Set-Location .\apps\desktop
npx electron-builder --win nsis               # 5. → ../../dist/InterviewCopilot-0.1.0-x64-setup.exe
Set-Location ..\..
# 6. 生成 SHA256SUMS.txt / BUILD-INFO.txt（§4.8，设计补充）
```

一次成包命令：

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
npm run build:installer
# 预期成功退出，产物：dist\InterviewCopilot-0.1.0-x64-setup.exe
```

> 说明（ADR-020）：`build:installer` = `build:server` → `build:jre` → `build` → electron-builder；`build` **仅**指 electron-vite 三端构建，不包含后端 jar/JRE。清理是 `build:installer` 的**执行前置**（基线 §11）：脚本内部是否内置清理以 TASK-012 定稿为准（设计补充），但发布流程必须保留步骤 0，不得依赖上一次构建的残留状态。根 `package.json` 为唯一准绳，变更时须同步本文与 DEVELOPMENT.md §2.6/§4。

### 4.10 构建失败时的处理原则

1. 先看**第一条**报错，忽略级联错误；
2. 区分环境问题（JDK/Node/网络/权限）与代码问题（编译/类型/测试失败）；
3. 失败就修因，**禁止**：跳过测试出包、注释校验、改锁版、手工塞产物进 `dist/`；
4. 打包配置/脚本行为变更必须同步本文与 DEVELOPMENT.md，并经评审；
5. 任何一次"发布构建失败后重试"都要重新从步骤 0 开始（清空 `apps/server/target`、`build`、`dist`、`apps/desktop/out`），避免残留产物污染。

---

## 5. 内置 JRE

### 5.1 为什么内置 JRE

用户机器不应要求预装 Java；V0.1 通过 `jlink` 从 Temurin 21 的 jmods 裁剪出**最小运行时**，随安装包携带，主进程以 `resources\runtime\bin\java.exe` 启动后端（基线 §4、ADR-010）。收益：安装包体积从"整包 JRE"量级降到约 60 MB 量级；代价：模块裁剪必须覆盖后端全部运行时依赖，因此必须做完整性验证（§5.5）。

### 5.2 前置条件：Temurin JDK（必须含 jmods）

- `jlink` 需要**完整 JDK** 的 `jmods` 目录，**JRE 不含 jmods，不能用于构建**；
- 基线实测环境：Temurin 21.0.12.1 LTS，`JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\`；`$env:JAVA_HOME\jmods` 必须存在；
- 构建脚本内引用路径必须加引号（`JAVA_HOME` 含空格）；
- 复核：

```powershell
"$env:JAVA_HOME\bin\jlink.exe" --version   # 预期输出 21.0.12.1
Test-Path "$env:JAVA_HOME\jmods"           # 预期 True
```

**失败处理**：`jlink` 报找不到模块 / 命令不存在 → 说明 `JAVA_HOME` 指向 JRE 或错误版本，按 DEVELOPMENT.md §9.2/§9.8 修复，不使用"用 JRE 凑合"的绕行方案。

### 5.3 jlink 完整命令

基线 §11 规定的模块列表与参数（逐字，不得自行增删模块或改参数；调整需 ADR）：

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
Remove-Item -Recurse -Force .\build\jre -ErrorAction SilentlyContinue

& "$env:JAVA_HOME\bin\jlink.exe" `
  --module-path "$env:JAVA_HOME\jmods" `
  --add-modules java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss,java.xml,java.desktop,java.instrument `
  --output .\build\jre `
  --strip-debug `
  --no-header-files `
  --no-man-pages `
  --compress=2
```

参数说明：

| 参数/值 | 作用 |
|---|---|
| `--module-path "$env:JAVA_HOME\jmods"` | 指定 Temurin JDK 的 jmods 目录 |
| `--add-modules java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss,java.xml,java.desktop,java.instrument,java.xml,java.desktop,java.instrument` | 基线 §11 固定的 9 个显式模块（传递依赖会被自动加入） |
| `--output .\build\jre` | 输出目录固定 `build/jre`（基线 §11；打包时映射为 `runtime/**`） |
| `--strip-debug` | 去除调试符号，减小体积 |
| `--no-header-files` | 不生成 JNI 头文件 |
| `--no-man-pages` | 不生成 man 文档 |
| `--compress=2` | 压缩运行时镜像；Temurin 21 上可能输出弃用告警，**不影响产物**，不得擅自替换为其他压缩取值 |

说明：

- 9 个模块是"显式 `--add-modules`"，实际运行时镜像还会包含其传递依赖（如 `java.xml`、`java.transaction.xa` 等），因此**不要**用"模块个数 = 9"判断完整性，以 §5.5 的启动 + `/health` 验证为准；
- 输出目录固定为 `build/jre`；`scripts/build-jre.ps1`（TASK-012）必须按此命令失败即非零退出，不能吞掉 jlink 错误；
- `build/` 被 `.gitignore` 忽略（基线 §3），JRE 不进 Git。

### 5.4 体积预期

| 项 | 预期量级 | 依据 |
|---|---|---|
| jlink 裁剪 JRE（`build/jre`） | 约 60 MB 量级 | ADR-010：约 60 MB vs 180 MB |
| 完整 JRE 回退 | 约 180 MB 量级 | ADR-010 |
| NSIS 安装包（含 Electron + jar + 裁剪 JRE） | 以实测为准（初步量级 100–150 MB） | 设计补充：受 Electron 版本、NSIS 压缩参数与 JRE 体积影响，本文不预填精确数字 |

体积检查命令：

```powershell
$bytes = (Get-ChildItem .\build\jre -Recurse -File | Measure-Object -Property Length -Sum).Sum
"build/jre = {0:N1} MB" -f ($bytes / 1MB)
```

> 设计补充：若 `build/jre` 明显小于 30 MB，优先怀疑 jlink 中途失败或模块缺失；明显大于 120 MB，优先怀疑误复制完整 JRE 到输出目录。两种情况都必须先跑 §5.5 验证，再决定是否继续打包。

### 5.5 模块完整性验证（必做，失败即停止发布）

验证目标：**用内置 java 启动后端 jar，健康检查返回 200 且数据库迁移成功**（基线 §11，TASK-012 验证项）。

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms

# 1) 准备一个临时验证数据目录（不要复用真实用户数据）
$env:ICP_DATA_DIR = Join-Path $env:APPDATA "InterviewCopilot-jre-verify"
$env:ICP_PORT     = "18799"
$env:ICP_LOCAL_TOKEN = ([guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N'))  # 64 个十六进制字符（32B），仅供本次验证
New-Item -ItemType Directory -Force -Path $env:ICP_DATA_DIR | Out-Null

# 2) 用内置 java 启动 jar（前台运行，另开一个终端做健康检查）
& .\build\jre\bin\java.exe -jar .\apps\server\target\interview-copilot-server-0.1.0.jar
```

另开一个终端执行：

```powershell
# 3) 健康检查（health 公开，无需令牌）
curl.exe -s -o NUL -w "HTTP %{http_code}`n" http://127.0.0.1:18799/api/v1/health
# 预期：HTTP 200

curl.exe -s http://127.0.0.1:18799/api/v1/health
# 预期：响应体包含 "status":"UP" 与 "db":"UP"（完整字段见 API.md）
```

判定标准（全部满足才算通过）：

| # | 判据 | 说明 |
|---|---|---|
| 1 | 内置 `java.exe` 能启动，进程不立即退出 | 证明 java.base/启动所需模块可用 |
| 2 | `GET /api/v1/health` 返回 HTTP 200 | 证明 Spring Boot/Tomcat 运行正常 |
| 3 | 响应中 `status=UP` 且 `db=UP` | 证明 `java.sql` + SQLite JDBC + Flyway 可用、迁移成功 |
| 4 | `logs/server.log` 无 `DB_MIGRATION_FAILED`、无 `NoClassDefFoundError`/`NoSuchMethodError` | 证明模块完整 |
| 5 | 结束进程后无残留 `java.exe` | 证明退出干净 |

模块覆盖与验证路径（设计补充：模块用途映射，作为排查参考）：

| 模块 | 主要支撑 | 验证方式 |
|---|---|---|
| `java.base` | JVM 基础/集合/并发 | 进程启动 |
| `java.logging` | 日志（SLF4J 后端桥接相关） | `logs/server.log` 有日志输出 |
| `java.naming` | Hikari/资源引用类型、JNDI 相关类 | 启动不报 `NoClassDefFoundError: javax/naming/...` |
| `java.management` | 运行时管理/MBean 相关 | 启动无 `NoClassDefFoundError: java/lang/management/...` |
| `java.sql` | SQLite JDBC、事务 | `/health` 的 `db=UP` |
| `java.net.http` | AI 供应商 HTTP 客户端（JDK HttpClient） | 配置供应商后"测试连通性"成功（可离线跳过，但需在冒烟记录说明） |
| `jdk.crypto.ec` | TLS 椭圆曲线套件 | 访问 HTTPS 供应商不报 `SSLHandshakeException`/`NoSuchAlgorithmException: EC` |
| `jdk.unsupported` | JNA/`sun.misc.Unsafe` | 凭据写入或启动不报 `IllegalAccessError`/`UnsatisfiedLinkError` |
| `java.security.jgss` | 安全认证相关（GSS/Kerberos 类引用） | 启动/请求不报相应 `ClassNotFoundException` |

结束验证进程：在该终端 `Ctrl+C`（手工验证场景）；生产环境退出由主进程调用 `POST /api/v1/admin/shutdown`（见 API.md），超时后 `taskkill /PID <pid> /T /F`。

> 设计补充：验证完成后可删除 `%APPDATA%\InterviewCopilot-jre-verify`；该目录仅用于构建机验证，不是用户数据目录，不随安装包分发。

### 5.6 回退方案：完整 JRE

若 jlink 在本机环境持续失败（jmods 缺失无法及时修复、磁盘/权限异常等），按基线 §11 回退为**复制完整 JRE**，**不得**用系统 `java` 打"假内置"包：

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
Remove-Item -Recurse -Force .\build\jre -ErrorAction SilentlyContinue

# 方式一（首选）：复制一个完整 Temurin 21 JRE 目录
Copy-Item -Recurse -Force "<完整 JRE 21 目录>" .\build\jre

# 方式二（仅当只有完整 JDK 时，设计补充）：直接复制 JDK 目录，体积更大
# Copy-Item -Recurse -Force "$env:JAVA_HOME" .\build\jre

Test-Path .\build\jre\bin\java.exe    # 预期 True
```

回退后必须：

1. 重新执行 §5.5 的完整性验证（完整 JRE 也需确认能启动并 `/health` 200）；
2. 在 `BUILD-INFO.txt`、发布记录与 `CHANGELOG`/发布说明中标注 `jreMode=full-fallback`，并按 §5.4 记录体积变化（安装包显著变大，属预期）；
3. 在发布说明中告知用户安装包体积偏大的原因，不影响功能；
4. 记录失败原因与修复计划，作为后续任务，避免长期以回退形态发布。

### 5.7 JRE 升级与维护

- JRE 版本跟随 JDK 基线（Temurin 21.0.12.1）；升级 JDK 属于版本基线变更，必须新增/登记 ADR，并同步基线 §1/§2、DEVELOPMENT.md、本文；
- 升级后必须重跑 §5.5 与 §9.3 冒烟，确认模块列表仍覆盖全部依赖（例如引入新的 HTTP/加密/数据库能力时可能要补模块）；
- 模块列表调整必须走 ADR（基线 §11 固定列表）；不得为"让某个库跑起来"随意加模块而不评审。

---

## 6. 安装包结构

### 6.1 输出目录 `dist/`

`electron-builder` 的 `directories.output` 指向仓库根 `dist/`（ELECTRON.md §14.1）。一次成功构建后，`dist\` 至少包含：

```text
dist\
├─ InterviewCopilot-0.1.0-x64-setup.exe   # 主交付物（NSIS 安装包，未签名）
├─ win-unpacked\                           # 解包目录（便于冒烟/排障，不直接分发）
├─ SHA256SUMS.txt                          # 校验清单（设计补充，§4.8 生成）
└─ BUILD-INFO.txt                          # 构建信息（设计补充，§2.4 生成）
```

**注意**：V0.1 不配置 `publish`、无自动更新，因此不生成 `latest.yml` 等更新元数据（基线 §0/§9.10）；是否生成 `.blockmap` 由 electron-builder 26.18.0 的默认行为决定，以实测为准，不作为交付物。

### 6.2 安装后的目录结构（预期）

```text
%LOCALAPPDATA%\Programs\Interview Copilot\      # perMachine=false 的默认安装目录（设计补充：以安装向导实际选择为准）
├─ Interview Copilot.exe                        # 主可执行文件
├─ resources\
│  ├─ app.asar                                  # out/main + out/preload + out/renderer
│  ├─ server\app.jar                            # extraResources：后端 jar
│  └─ runtime\                                  # extraResources：内置 JRE
│     ├─ bin\java.exe
│     └─ lib\modules 等
├─ locales\
└─ Uninstall Interview Copilot.exe
```

用户数据**不在**安装目录，位于 `%APPDATA%\InterviewCopilot`（§8.4），卸载保留（§8.7）。

### 6.3 asar 内容

- `asar: true`（基线 §11）：`out/main`、`out/preload`、`out/renderer` 打包进 `resources\app.asar`；
- `files` 为 `out/**` + `package.json` + `!node_modules/**` + `node_modules/electron-log/**`：
  源码、`resources/`（打包源目录）与其余 `node_modules` 均不进入 asar；
- **为什么还要放行 `electron-log`**：主进程/预加载运行时唯一的外部 `require` 是 `electron-log/main`
  （其余 vue/element-plus/markdown-it 等都被 Vite 打进 `out/renderer`）。TASK-058 实测：
  完全排除 `node_modules` 会导致启动即报 JS 错误；只放行该包后 asar 从 **77.78 MB → 1.81 MB**、
  第三方 `.map` 从 **2309 → 0**，应用功能不受影响；
- asar 是只读归档，**日志与数据目录永远不在 asar 内**（日志写入数据目录，基线 §4）；
- 主进程定位资源的路径规则（ELECTRON.md §5.1）：生产 `app.isPackaged === true` 时
  - jar：`path.join(process.resourcesPath, 'server', 'app.jar')`
  - java：`path.join(process.resourcesPath, 'runtime', 'bin', 'java.exe')`
- 生产配置不加载远程内容；asar 内只有本地资源。

### 6.4 extraResources 映射（基线 §11）

| 源（相对 `apps/desktop`） | 目标（安装包 `resources\` 下） | 运行时路径 | 说明 |
|---|---|---|---|
| `../server/target/interview-copilot-server-0.1.0.jar` | `server/app.jar` | `resources\server\app.jar` | 后端 fat jar，重命名固定为 `app.jar` |
| `../../build/jre` | `runtime` | `resources\runtime\**` | jlink 裁剪 JRE（或完整 JRE 回退） |

`electron-builder.yml` 中对应片段（与 ELECTRON.md §14.1 一致）：

```yaml
extraResources:
  - from: ../server/target/interview-copilot-server-0.1.0.jar
    to: server/app.jar
  - from: ../../build/jre
    to: runtime
```

校验方法（打包后、安装前）：

```powershell
# win-unpacked 中确认映射生效
Test-Path .\dist\win-unpacked\resources\server\app.jar          # 预期 True
Test-Path .\dist\win-unpacked\resources\runtime\bin\java.exe    # 预期 True
Test-Path .\dist\win-unpacked\resources\app.asar                # 预期 True
```

> 设计补充：`extraResources` 的 `from` 相对 electron-builder 项目目录（`apps/desktop`）解析；若 TASK-012 实测路径解析不同，以实测为准并回填本文与 ELECTRON.md §14.1。

### 6.5 NSIS 参数（基线 §11 逐字要求）

| 参数 | 值 | 用户可见效果 |
|---|---|---|
| 安装类型 | 非一键安装（`oneClick: false`） | 显示安装向导，可逐步确认 |
| 安装范围 | `perMachine: false`（按用户安装） | 安装到用户目录，**无需管理员权限** |
| 安装目录 | 允许修改（`allowToChangeInstallationDirectory: true`） | 用户可在向导中选择目录 |
| 桌面快捷方式 | 创建（`createDesktopShortcut: true`） | 桌面出现 `Interview Copilot` 快捷方式 |
| 开始菜单快捷方式 | 创建（`createStartMenuShortcut: true`） | 开始菜单出现 `Interview Copilot` |
| 卸载数据 | `deleteAppDataOnUninstall: false` | 卸载**保留**用户数据（§8.7） |

补充项（来自 ELECTRON.md §14.1 示例，设计补充，不改变基线硬要求）：

| 参数 | 值 | 说明 |
|---|---|---|
| `shortcutName` | `Interview Copilot` | 快捷方式名称（可见产品名） |
| `runAfterFinish` | `true` | 安装完成可勾选"立即运行" |
| `installerLanguages` | `zh_CN` | 中文安装向导 |
| `win.requestedExecutionLevel` | `asInvoker` | 不请求管理员提权 |
| `win.target` | `nsis` / `x64` | 仅生成 x64 NSIS 安装包 |

### 6.6 artifactName 与示例

- 模式（基线 §11，逐字）：`artifactName=InterviewCopilot-${version}-${arch}-setup.${ext}`
- 0.1.0 x64 实际文件名：`InterviewCopilot-0.1.0-x64-setup.exe`
- `${version}` 来自 `apps/desktop/package.json` 的 `version`（必须与 §2.2 三处一致）；`${arch}` 为 `x64`；`${ext}` 为 `exe`；
- V0.1 只构建 x64，不产出 `arm64` 变体；未来若增加架构，命名自动跟随模式，不需要改模板。

### 6.7 安装包内不含的内容

- 不含源码、`node_modules`（`electron-log` 除外，见 §6.3）、测试代码、`docs/`；
- 不含任何第三方 `.map`（TASK-058 实测：`asar list` 中 `.map` 命中数为 **0**）；
- 不含开发配置（Vite dev server 地址、JDWP 调试参数等）；
- 不含任何明文 API Key（Key 只在 Windows 凭据管理器/DPAPI，见 SECURITY.md）；
- 不含自动更新组件与更新元数据；
- 不含会改变 Windows 安全策略/录屏可见性的任何能力（产品红线）。

---

## 7. 签名策略

### 7.1 V0.1 不签名（ADR-011）

- 构建与发布**不使用代码签名证书**，不配置签名脚本；`electron-builder` 不进行 Authenticode 签名；
- 未签名属**已知且预期**的状态，不是构建缺陷；发布说明与本文必须向用户明示（基线 §11）；
- 未签名不影响功能，但影响信任链：Windows SmartScreen/企业安全软件可能拦截或提示；
- 内部分发时以"来源可信 + SHA-256 校验"弥补无签名的信任缺口（§7.3）。

### 7.2 SmartScreen 提示与用户引导

用户首次运行未签名安装包时，Windows 可能显示"Windows 已保护你的电脑"（SmartScreen）。引导口径（写入发布说明与用户支持话术）：

1. 说明原因：安装包未做商业代码签名（V0.1 的既定策略），SmartScreen 因此保守提示；
2. 说明来源：安装包来自团队正式发布渠道（内网共享/指定发布人），并给出该版本的 SHA-256 指纹；
3. 操作指引：点击"更多信息" → 核对文件名与来源 → 由用户自行决定"仍要运行"；
4. **禁止**引导用户关闭 SmartScreen、关闭 Defender 实时保护或修改系统安全策略；
5. 若用户所在组织有 AppLocker/WDAC 等策略限制，交由组织 IT 按"哈希白名单"处理（设计补充），发布方不提供绕过手段。

需要提示的风险：未签名安装包可能被篡改且无法通过证书校验；因此"逐版本公布 SHA-256 + 内网可信渠道"是 V0.1 的主要防线。

### 7.3 完整性校验（用户侧）

```powershell
# 用户收到安装包后先校验哈希，再运行
Get-FileHash .\InterviewCopilot-0.1.0-x64-setup.exe -Algorithm SHA256
# 与发布方公布的 SHA256SUMS.txt / 发布记录逐字比对
```

发布方职责：在发布说明中给出安装包 SHA-256 与文件大小；支持人员收到"安装包报毒/被拦"反馈时，先核对哈希，再判断是"未签名误报"还是"文件被替换"。

### 7.4 未来代码签名预留

- **预留**：后续版本（不早于 V0.2）评估 OV/EV 代码签名证书；签名接入点固定在 `electron-builder` 的 `win.signingHashAlgorithms`/证书配置，不修改业务代码；
- **不预留的**：V0.1 不引入证书、不引入签名服务、不接受"临时自签名证书"作为发布件（自签名同样触发拦截且更易误导用户）；
- 一旦引入签名：必须重新走 §9 发布检查单，验证签名后的安装包可正常安装/卸载，并更新本文 §7.1、SECURITY.md 供应链章节与发布说明。

### 7.5 winCodeSign 符号链接失败处理（基线 §11）

**现象**：`electron-builder` 打包时下载/解压 `winCodeSign` 失败，报 `Cannot create symbolic link`（`EPERM`）等错误。原因是 `winCodeSign` 包内含 macOS 符号链接，Windows 默认权限无法创建符号链接。

**处理优先级（基线 §11：首选前者）**：

1. **首选：启用 Windows 开发者模式**
   - 设置 → 系统 → 开发者选项 → 打开"开发人员模式"（通常需管理员权限，可能需重启）；
   - 重跑 `npx electron-builder --win nsis`；
   - 启用后 `winCodeSign` 可正常解压，图标/版本资源保留，产物形态最佳。
2. **兜底：跳过签名与可执行文件编辑**

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms\apps\desktop
npx electron-builder --win nsis --config.win.signAndEditExecutable=false
```

   - 取舍：跳过 `signAndEditExecutable` 后，electron-builder 不执行 rcedit，**exe 的图标与版本资源可能缺失/保持默认**（基线 §11 明确要求"接受图标/版本资源限制"）；
   - 该模式仅用于**确实无法启用开发者模式**的构建机，且必须在发布记录中写明"使用了 `signAndEditExecutable=false`"；
   - 注意：`ELECTRON.md §14.1` 的示例配置中已写入 `win.signAndEditExecutable: false`，属于兜底形态的示例；能启用开发者模式的构建机应**删除该行**，以获得图标/版本资源（与基线 §11"首选开发者模式"一致）。
3. **禁止**：强行把压缩包解压到系统目录、修改系统符号链接策略、关闭杀软来"凑合"打包。

**验证**：`npm run build:installer` 成功产出 `dist\InterviewCopilot-0.1.0-x64-setup.exe`，并在 §9.3 冒烟中确认安装/启动/图标表现可接受。

---

## 8. 安装、首次启动、升级、回滚、卸载

### 8.1 系统要求（用户可见口径）

| 项 | 要求 |
|---|---|
| 操作系统 | Windows 11 64 位（基线实测）；Windows 10 22H2 64 位未列入 V0.1 验收矩阵（§10.10） |
| 架构 | x64 |
| 内存/磁盘 | 未在基线中量化；设计补充：建议 ≥4 GB 内存、≥500 MB 磁盘可用（含数据与日志增长空间） |
| 其他 | 无需预装 Java；无需管理员权限（按用户安装）；无需联网即可启动（AI 问答需联网访问供应商） |

### 8.2 安装

1. 校验安装包 SHA-256（§7.3）；
2. 双击 `InterviewCopilot-0.1.0-x64-setup.exe`；
3. 如出现 SmartScreen 提示，按 §7.2 引导处理；
4. 在向导中选择安装目录（默认 `%LOCALAPPDATA%\Programs\Interview Copilot`）；
5. 完成安装，勾选"立即运行"或从桌面/开始菜单启动；
6. **预期**：桌面与开始菜单出现 `Interview Copilot` 快捷方式；安装目录出现 `Interview Copilot.exe`、`resources\`、卸载程序；数据目录在首次启动后生成。

**失败排查**：安装被安全软件拦截 → §10.2；安装目录权限/不在用户可写位置 → 使用默认目录；安装包损坏 → 哈希不符，重新获取。

### 8.3 首次启动

启动顺序（基线 §4，用户可见行为）：

1. 单实例锁生效（第二次启动会聚焦已有窗口，属预期）；
2. 主进程解析数据目录 `%APPDATA%\InterviewCopilot`；
3. 选择端口（18765 起，占用则 18766–18774，最多 10 次尝试）；
4. 生成 32B 随机令牌（仅内存，不落盘）；
5. 以 `resources\runtime\bin\java.exe -jar resources\server\app.jar` 拉起 Java 子进程，注入 `ICP_DATA_DIR`/`ICP_PORT`/`ICP_LOCAL_TOKEN` 等环境变量；
6. 轮询 `GET /api/v1/health`（间隔 250 ms，超时 45 s）；
7. 就绪后显示主窗口（1280×820，最小 1024×680）；启动期显示本地启动画面（不加载远程内容）；
8. 首次启动会创建 SQLite 数据库并执行 Flyway `V1`/`V2` 迁移；
9. 首次运行可能出现 Windows 防火墙询问（Java 监听 127.0.0.1），按 DEVELOPMENT.md §9.9 处理。

**预期**：主窗口正常显示；设置页/关于页显示版本 `0.1.0`；`%APPDATA%\InterviewCopilot` 下生成 `data\interview-copilot.db`、`logs\main.log`、`logs\server.log`、`window-state.json`。

### 8.4 数据目录

生产数据目录固定为 **`%APPDATA%\InterviewCopilot`**（主进程显式 `app.setPath('userData', …)`，基线 §4）；开发数据目录为 `%APPDATA%\InterviewCopilot-dev`（开发用，发布无关）。结构：

```text
%APPDATA%\InterviewCopilot\
├─ data\
│  └─ interview-copilot.db        # SQLite 主库
│     （WAL 模式下伴随 interview-copilot.db-wal / -shm）
├─ logs\
│  ├─ main.log                    # Electron 主进程日志（electron-log）
│  └─ server.log                  # Java 后端日志
├─ window-state.json              # 主窗口/悬浮窗几何状态（ADR-012）
└─ secrets\<providerCode>.bin     # 仅当用户明确确认降级 DPAPI 后存在（基线 §9.2 / ADR-019）
```

要点：

- 数据目录与安装目录分离：卸载程序**不会**删除数据目录（§8.7）；
- 备份必须同时包含 `.db`、`.db-wal`、`.db-shm`（WAL 模式，ADR-014）；只拷 `.db` 不保证一致；
- `window-state.json` 仅窗口位置/尺寸，删除只影响窗口恢复位置；
- 凭据默认存 Windows Credential Manager；**CredMan 写入失败时默认不保存并提示失败，仅在用户明确确认后才降级 DPAPI** 写 `secrets\<providerCode>.bin`，设置页持续展示"降级存储"状态（基线 §9.2 / ADR-019）；
- 日志不含明文 Key；提示词/回答默认不写日志（`privacy.logPromptContent=false`，基线 §9.7）。

### 8.5 升级（覆盖安装）

V0.1 无自动更新，升级方式为"下载新版本安装包 → 覆盖安装"（基线 §0/§9.10）：

1. **升级前备份**（强烈建议，尤其跨版本）：正常退出应用后复制 `%APPDATA%\InterviewCopilot\` 整目录（或至少 `data\` 三件套 + `window-state.json`）到独立位置；
2. 退出应用，确认无 `Interview Copilot.exe`/`java.exe` 残留；
3. 运行新版本安装包（如 `InterviewCopilot-0.1.1-x64-setup.exe`），按向导覆盖安装；
4. 启动新版本：主进程照常拉起 Java；**Flyway 在启动时自动执行新增迁移**（`validate-on-migrate=true`，已应用迁移不得被修改）；
5. 核对：关于页版本号、`/health`（经应用正常使用即可间接验证）、历史会话可读、供应商配置仍有效（凭据在 CredMan/DPAPI，不在数据库明文）。

升级约束：

- 不得修改已发布的历史迁移文件（`V1__...`/`V2__...`），否则新版本启动会因校验失败报 `DB_MIGRATION_FAILED` 并拒绝启动；
- 升级不改变数据目录路径，数据原地延续；
- 升级失败时按 §10.5 处理，不要手工改 `flyway_schema_history`。

### 8.6 回滚（重装旧版 + 数据恢复）

**关键事实：Flyway 没有自动回滚**（`clean-disabled=true`，无 undo 迁移）。新版本一旦执行了新迁移，旧版本通常无法直接读取新结构的数据库（校验失败或结构不兼容），因此回滚必须"重装旧版 + 用升级前备份恢复数据"：

```mermaid
flowchart TD
  A["发现新版本问题"] --> B["退出应用，确认无残留进程"]
  B --> C["备份当前数据目录（保留现场，勿直接覆盖）"]
  C --> D["安装/重装旧版本安装包（覆盖安装）"]
  D --> E["用升级前备份恢复 data 三件套 + window-state.json"]
  E --> F["启动旧版本，验证 /health 与历史数据"]
  F --> G["记录回滚原因与版本，通知分发渠道"]
```

步骤要点：

1. 备份当前 `%APPDATA%\InterviewCopilot`（保留证据，不要覆盖升级前备份）；
2. 运行旧版安装包覆盖安装（安装包文件名含对应版本号，务必确认版本）；
3. 恢复升级前备份：将备份中的 `data\interview-copilot.db`（及 `-wal`/`-shm`）、`window-state.json` 覆盖回数据目录；**不要**恢复整个目录中的 `logs/`（保留新日志供分析，按需处理）；
4. 启动旧版，确认 `/health` UP、数据库迁移状态与旧版一致、历史会话可读；
5. **禁止**：手工删除 `flyway_schema_history` 行、手工改 schema、用 `PRAGMA writable_schema` 等方式"硬降级"——这会破坏后续升级链；
6. 若升级前未备份且新迁移已执行：视为数据不可回退，只能前向修复（热修版），并在发布记录说明（设计补充）。

### 8.7 卸载与彻底清理

**正常卸载（保留数据）**：

1. 设置 → 应用 → 已安装的应用 → `Interview Copilot` → 卸载（或运行安装目录下 `Uninstall Interview Copilot.exe`）；
2. `deleteAppDataOnUninstall=false`（基线 §11）：`%APPDATA%\InterviewCopilot` **保留**，重新安装/升级后可继续使用历史数据；
3. **预期**：安装目录与快捷方式被移除；数据目录仍在；无残留 `Interview Copilot.exe`/`java.exe` 进程。

**彻底清理（用户主动要求或排障重置）**：

```powershell
# 1) 确认应用已退出且无残留进程（先看进程，再结束本项目的进程）
Get-Process -Name "Interview Copilot", java -ErrorAction SilentlyContinue

# 2) 删除用户数据（不可恢复；先自行备份需要的会话/设置）
Remove-Item -Recurse -Force "$env:APPDATA\InterviewCopilot"

# 3) 删除可能残留的按用户安装目录（若卸载未清理干净；路径以实际安装位置为准）
Test-Path "$env:LOCALAPPDATA\Programs\Interview Copilot"

# 4) 可选：清理 Windows 凭据管理器中的条目
#    target 形如：InterviewCopilot:ai-provider:<providerCode>，用户名 interview-copilot
#    （设置 → 控制面板/凭据管理器 → Windows 凭据 → 删除对应条目）
```

彻底清理注意事项（设计补充）：卸载程序不保证删除 Windows 凭据管理器中的供应商 Key 条目；需要彻底清除凭据时按上一步手工删除对应 target；在用户已明确确认"降级存储"（ADR-019）的场景下，删除 `%APPDATA%\InterviewCopilot\secrets\` 即可随数据目录一并清除。

### 8.8 生命周期流程图

```mermaid
flowchart LR
  A[下载安装包] --> B[SHA-256 校验]
  B --> C[NSIS 按用户安装]
  C --> D[启动: 单实例锁/选端口/令牌]
  D --> E[spawn 内置 java + app.jar]
  E --> F[健康检查 250ms/45s]
  F --> G[主窗口 + Flyway 迁移]
  G --> H[使用: 供应商/问答/历史/悬浮窗]
  H --> I{升级?}
  I -- 是 --> J[备份数据 → 覆盖安装 → 自动迁移]
  I -- 否 --> K{卸载?}
  K -- 是 --> L[卸载保留数据]
  L --> M[可选彻底清理]
```

---

## 9. 发布检查单

> 本检查单是"可以发布"的唯一判据。任一项不通过 → 不发布；修复后从 §9.1 重新开始。

### 9.1 构建前置

- [ ] 工作区干净（`git status --porcelain` 无输出），当前提交即准备打 tag 的提交；
- [ ] 版本号三处一致（根 `package.json`、`apps/desktop/package.json`、`apps/server/pom.xml` 均为 `0.1.0`）；
- [ ] `package-lock.json` 已提交且与 `package.json` 同步（`npm ci` 可成功）；
- [ ] **发布产物目录已清空**：`apps/server/target`、`build`、`dist`、`apps/desktop/out` 均不存在（ADR-020；§4.2 步骤 0 已执行）；
- [ ] PowerShell 执行策略已设为 `RemoteSigned`（CurrentUser），或本次发布所有命令统一使用 `npm.cmd`（§3.2）；
- [ ] `npm run check:env` 0 FAIL（TASK-004 落地后）；
- [ ] `npm run verify` 通过（lint + test + 构建），无跳过/注释测试；
- [ ] 构建机工具链符合 §3.1（Node 24.18.0、npm 11.16.0、Temurin 完整 JDK 21.0.12.1、Maven 3.10.0：`mvn.cmd` 或 `apps/server/mvnw.cmd` 二选一可用）；
- [ ] 磁盘可用 ≥10 GB，无残留 `electron`/`java` 进程占用产物目录；
- [ ] 如启用开发者模式以规避 winCodeSign 失败，已确认并记录（§7.5）。

### 9.2 产物校验

- [ ] `dist\InterviewCopilot-0.1.0-x64-setup.exe` 存在，文件名与 `artifactName` 模式一致；
- [ ] `dist\win-unpacked\resources\app.asar` 存在；
- [ ] `dist\win-unpacked\resources\server\app.jar` 存在；
- [ ] `dist\win-unpacked\resources\runtime\bin\java.exe` 存在；
- [ ] §5.5 内置 JRE 完整性验证通过（内置 java 启动 jar + `/health` 200）；
- [ ] `dist\SHA256SUMS.txt` 已生成且哈希与安装包一致；
- [ ] `dist\BUILD-INFO.txt` 已生成（version/commit/buildNumber/buildTime/jreMode）；
- [ ] 安装包内**不**含源码/`node_modules`/调试配置，不含自动更新组件。

### 9.3 冒烟测试（基线 §11 验收冒烟，逐项勾选）

- [ ] **安装**：在干净测试机（无 Java、普通用户）双击安装包可完成安装，无需管理员权限；
- [ ] **启动**：从桌面/开始菜单启动，主窗口正常显示（1280×820，最小 1024×680）；
- [ ] **健康**：本地服务就绪（主窗口可用或日志显示 READY），`GET /api/v1/health` 返回 200 且 `status=UP`、`db=UP`；
- [ ] **迁移**：首次启动数据库迁移成功（`data\interview-copilot.db` 生成，`logs\server.log` 无迁移错误）；
- [ ] **配置供应商**：设置页可创建/编辑供应商并保存 Key（Key 不以明文出现在界面/日志/数据库）；
- [ ] **提问流式**：选择供应商+模型，提问后流式返回（含 Markdown 渲染、可取消、可复制）；
- [ ] **历史持久化**：会话在历史页可见，重启应用后仍存在；
- [ ] **悬浮窗/快捷键**：悬浮窗可显示/隐藏/拖动/置顶，默认快捷键 `CommandOrControl+Shift+Space` 等可用（冲突时设置页有提示）；
- [ ] **退出无残留**：正常退出后任务管理器中无 `Interview Copilot.exe`/`java.exe` 残留，端口 18765 已释放；
- [ ] **卸载保留数据**：卸载后安装目录与快捷方式移除，`%APPDATA%\InterviewCopilot` 仍在；重装后可继续使用历史数据。

> 设计补充：冒烟可用 `scripts/smoke.ps1`（TASK-013）辅助，但"提问流式/历史/悬浮窗"等交互项需人工或 E2E 覆盖；E2E 用例编号与详细步骤见 TEST-PLAN.md，本文只引用其验收清单，不重复展开。

### 9.4 文档与版本

- [ ] `CHANGELOG.md` 含 `## [0.1.0]` 条目，分类与内容准确，无未发布功能描述；
- [ ] 12 份 `docs/*.md` 版本头与本次版本一致，与基线无冲突（一致性检查见基线 §15）；
- [ ] 本文 §1.2 交付物清单与 §11.4 发布记录已回填；
- [ ] 用户在发布说明中能看到：版本号、系统要求、SmartScreen 说明、SHA-256、已知限制（不签名/无自动更新/未在 Win10 验收）。

### 9.5 SHA-256 与发布记录

- [ ] 安装包 SHA-256 已计算（§4.8）并写入 `dist\SHA256SUMS.txt`；
- [ ] 构建号与 git commit 已记录（§2.4）；
- [ ] 发布记录表（§11.4）已填入：版本、日期、构建号、commit、JRE 模式、安装包哈希、状态；
- [ ] 发布说明中的哈希与 `SHA256SUMS.txt` 一致（发布前逐字核对，避免复制粘贴错误）。

### 9.6 Git tag 与发布

```powershell
Set-Location C:\Users\Lenovo\Desktop\ms
git status --porcelain      # 预期无输出
git tag -a v0.1.0 -m "Interview Copilot 0.1.0"
git show v0.1.0 --stat      # 确认 tag 指向预期提交
git push origin v0.1.0      # 推到远端（内网 Git 服务）
```

- tag 命名：`v<version>`（如 `v0.1.0`），与 `CHANGELOG`、安装包名一致；
- tag 必须指向**打包时使用的 commit**；打完包后不得再修改源码，否则哈希与 tag 的对应关系失效；
- 发布顺序建议：产物校验 → 冒烟 → 归档制品 → 打 tag → 更新发布记录/CHANGELOG → 分发；
- 若 tag 打错：删除本地/远端的错误 tag（`git tag -d v0.1.0`、`git push origin :refs/tags/v0.1.0`）后重打，并在发布记录说明（设计补充，尽量避免）。

### 9.7 发布失败/中止

- 任一检查项失败：标记本次发布中止，**不**在失败状态下把安装包发出去；
- 已分发的"问题版本"按 §8.6 回滚流程处理，发布记录状态标为"已回滚/撤回"；
- 中止原因写入发布记录（简要），作为下个版本的输入。

---

## 10. 故障排查

### 10.1 排障总览

| 现象 | 首要检查 | 详见 |
|---|---|---|
| 安装包被拦截/删除/报毒 | 哈希是否一致、安全软件隔离区、SmartScreen | §10.2 |
| 启动后黑屏/白屏 | `main.log` 渲染加载错误、窗口几何、GPU | §10.3 |
| 提示"本地服务启动失败" | `main.log` 的 spawn/退出码、`server.log` | §10.4 |
| 启动即退出、连接不上 | 迁移失败、端口占用、jar/java 缺失 | §10.4/§10.5/§10.7 |
| 保存 Key 失败 | Credential Manager 服务、是否已由用户明确确认降级 DPAPI | §10.6 |
| 提示 18765–18774 全被占用 | 端口占用进程 | §10.7 |
| 后端报类缺失/加密异常 | 内置 JRE 模块缺失 | §10.8 |
| 界面模糊/点击错位 | DPI 缩放/多显示器 | §10.9 |
| Win10 上异常 | 未在验收矩阵（以 Win11 为基准） | §10.10 |

日志位置（生产）：

```text
%APPDATA%\InterviewCopilot\logs\main.log      # Electron 主进程
%APPDATA%\InterviewCopilot\logs\server.log    # Java 后端
```

实时查看：

```powershell
Get-Content "$env:APPDATA\InterviewCopilot\logs\main.log" -Wait -Tail 100
Get-Content "$env:APPDATA\InterviewCopilot\logs\server.log" -Wait -Tail 100
```

> 设计补充：日志中不应出现明文 Key/令牌；若发现，按安全事件处理（SECURITY.md），不要直接转发原始日志到公开渠道。

### 10.2 杀毒软件/安全软件拦截

**现象**：安装包下载后被删除/隔离；安装中途被杀软终止；`node_modules` 或 `dist` 文件被锁/改名导致构建失败；`java.exe` 被隔离导致启动失败。

**原因**：安装包未签名（ADR-011），启发式扫描/信誉库对未知 exe 敏感；`java.exe` 与 Electron 二进制也可能被误报。

**处理**：

1. 先核对安装包 SHA-256（§7.3）：不一致 → 文件被替换/损坏，重新获取，不要运行；
2. 一致 → 向用户说明"未签名导致的预期拦截"，引导其在核对来源后加入信任；**不得**指导用户关闭 Defender/SmartScreen；
3. 企业环境：由 IT 按哈希/路径做白名单或应用控制策略（设计补充）；
4. 构建机：将仓库目录、`%APPDATA%\InterviewCopilot` 加入安全软件排除项（需管理员且组织策略允许），避免构建/运行被锁文件；
5. 若系统提示 `java.exe` 被隔离：从安装包重新安装（或 `win-unpacked` 验证），不要从网络随意下载 java。

**验证**：安装包哈希与发布记录一致；安装完成且启动正常。

### 10.3 启动黑屏/白屏

**现象**：启动画面后主窗口全黑/全白，无内容；或窗口在屏幕外看不见。

**排查**：

1. 看 `main.log`：是否有 `did-fail-load`、渲染进程崩溃（`render-process-gone`）、CSP 拦截等记录；
2. 窗口几何：`window-state.json` 记录的位置可能来自已断开的显示器（多屏/缩放变化），导致窗口在屏幕外；
3. 渲染资源：安装目录 `resources\app.asar` 是否存在、是否损坏（重装验证）；
4. GPU/驱动：更新显卡驱动；仅在**诊断**时尝试以 `--disable-gpu` 启动（设计补充，不作为发布配置）；
5. 若为生产包，确认没有把 dev URL 打进去（生产应加载 `out/renderer/index.html`，见 ELECTRON.md）。

**处理和验证**：

- 退出应用 → 将 `%APPDATA%\InterviewCopilot\window-state.json` 改名/删除（只重置窗口位置）→ 重启；
- 仍黑屏：重装安装包；仍失败则收集 `main.log` 与系统信息上报；
- 验证：主窗口内容正常、可交互，无 CSP 报错。

### 10.4 Java 子进程失败

**现象**：启动时弹窗"本地服务启动失败/超时/已退出"；主窗口不可用。

**排查顺序**：

1. `main.log` 中检索关键字：`spawn`、`java`、`exit`、`health`、`ENOENT`、`runtime`、`app.jar`；
   - 出现 `ENOENT` 指向 `resources\runtime\bin\java.exe` → 内置 JRE 缺失/被杀软隔离（§10.2）；
   - 指向 `resources\server\app.jar` → jar 缺失（安装不完整，重装）；
   - READY 前 `exit code != 0` → 看 `server.log`；
2. `server.log` 中检索：`APPLICATION FAILED TO START`、`Caused by`、`DB_MIGRATION_FAILED`、`NoClassDefFoundError`、`UnsatisfiedLinkError`；
3. 手工复现（构建机/排障机）：

```powershell
# 用安装目录内的内置 java 直接启动，观察控制台输出
$install = "$env:LOCALAPPDATA\Programs\Interview Copilot"

# 关键：先把生产数据复制到临时目录（含 -wal/-shm），不要直接对生产库执行 Flyway
$tmp = Join-Path $env:TEMP "ICP-diag-$(Get-Date -Format 'yyyyMMdd-HHmmss')"
New-Item -ItemType Directory -Force -Path (Join-Path $tmp 'data') | Out-Null
Copy-Item "$env:APPDATA\InterviewCopilot\data\*" (Join-Path $tmp 'data') -Force
$env:ICP_DATA_DIR = $tmp
$env:ICP_PORT = "18765"
$env:ICP_LOCAL_TOKEN = ([guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N'))
& "$install\resources\runtime\bin\java.exe" -jar "$install\resources\server\app.jar"
```

> 注意：直接用 `%APPDATA%\InterviewCopilot` 启动 jar 会让 Flyway 对**生产库**执行迁移；jar 版本与数据不匹配时有改库风险。排障一律使用上面的临时副本（设计补充），确认原因后再按 §8.6 对生产数据做备份/回滚。

4. 常见原因与处理：

| 原因 | 特征 | 处理 |
|---|---|---|
| 内置 JRE 模块缺失 | `NoClassDefFoundError`/`NoSuchMethodError`/TLS 异常 | §10.8，修复后重出安装包 |
| 数据库迁移失败 | `server.log` 有 Flyway 错误、`DB_MIGRATION_FAILED` | §10.5 |
| 端口全占用 | 主进程日志记录 10 个端口失败 | §10.7 |
| 数据目录不可写 | 启动报权限/IO 错误 | 检查 `%APPDATA%\InterviewCopilot` 权限/磁盘满 |
| 杀软隔离 java.exe | `ENOENT` 且文件不存在 | §10.2 |
| 主进程崩溃重启 3 次后放弃 | `main.log` 有 2/5/10 s 退避记录 | 按本表逐项排查后重启应用 |

> 基线 §4：Java 异常退出时主进程最多自动重启 3 次（退避 2 s/5 s/10 s），仍失败弹窗并提供"打开日志目录"。排查时以首次失败的原因为准。

### 10.5 数据库迁移失败

**现象**：应用拒绝启动；`server.log` 出现 Flyway 异常；错误码 `DB_MIGRATION_FAILED`（基线 §7.4）。常见原因：

- 新版本迁移 SQL 语法错误（SQLite 不支持某些语法）；
- 历史迁移文件被修改后 checksum 变化（`validate-on-migrate=true`）；
- 数据库文件损坏/被外部工具写坏；
- 数据目录权限、磁盘满、`.db-wal`/`.db-shm` 与主库不匹配。

**处理**：

1. 立即备份 `%APPDATA%\InterviewCopilot\data\`（含 `-wal`/`-shm`）与 `server.log`；
2. 阅读 `server.log` 中第一条 Flyway 异常（迁移脚本名、checksum、SQL 错误），判断是发布问题还是环境问题；
3. **禁止**手工修改 `flyway_schema_history`、手工删表/改 schema、使用 `clean`（`clean-disabled=true`）；
4. 已发布版本的问题：回滚到旧版本 + 恢复升级前备份（§8.6），并前向修复（新迁移）后重新发布；
5. 开发/构建机环境：确认历史迁移文件未被修改（`git diff` 检查 `db/migration`），确认使用的是预期 jar。

**验证**：修复后启动，`/health` 返回 `db=UP`，历史数据完整，`flyway_schema_history` 中迁移记录连续。

### 10.6 Credential Manager 失败

**现象**：保存供应商 Key 失败，界面提示凭据写入失败（`CONFIG_CREDENTIAL_WRITE_FAILED`）；应用默认**不保存**该 Key；仅在用户明确确认后才可能以"降级存储"方式保存。

**原因**：Windows Credential Manager 服务（VaultSvc）未运行/被组策略限制；远程会话/权限问题；JNA 原生库被拦截。

**处理**：

1. `services.msc` 确认"Credential Manager"服务运行（需管理员）；
2. 仅在本机登录会话中操作，避免远程桌面/服务账户会话；
3. 按基线 §9.2（ADR-019）：CredMan 写入失败时**默认不保存并提示失败**；**只有用户明确确认后**才降级 DPAPI，写入 `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`，并在设置页**持续展示**"降级存储"状态；不得默认静默降级、不得替用户默认选择降级；
4. 启动时若 CredMan 不可用，应用不阻塞启动，但禁用保存并提示；
5. **禁止**把明文 Key 写入配置文件、环境变量、数据库或日志来"绕过"问题；
6. 检查杀软是否拦截 JNA（§10.2）；凭据相关改动需 SECURITY.md 评审。

**验证**：重新保存后 `GET /api/v1/providers` 只返回 `hasCredential` 与末 4 位 `keyHint`，无明文；供应商连通性测试成功；若处于降级存储，设置页持续显示该状态。

### 10.7 端口占用

**现象**：主进程日志显示实际端口为 18766–18774 中某个；极端情况 18765–18774 全被占用导致启动失败；提示"端口均被占用"。

**说明**：默认端口 18765，被占用时依次尝试 18766–18774（最多 10 次），属**预期可回退**行为（基线 §4）。这不是故障，除非 10 个端口全被占用。

**排查**：

```powershell
Get-NetTCPConnection -LocalPort 18765 -State Listen | Select-Object LocalPort, OwningProcess
Get-Process -Id <pid> | Select-Object Id, ProcessName, Path
# 确认是本项目残留的 electron/java 后再结束：
# taskkill /PID <pid> /T /F
```

- 确认是本项目残留进程后再结束；不要误杀其他软件；
- 全部端口被占：关闭占用程序（或结束本项目残留），重启应用；
- 前端/自动化不要写死 18765，一律使用 `window.icp.backend.getEndpoint()` 返回的 `apiBase`（基线 §4）。

**验证**：应用启动就绪，健康检查使用实际端口返回 200；退出后端口释放。

### 10.8 内置 JRE 模块缺失

**现象**：安装后启动失败或运行中特定功能失败，`server.log` 出现类加载/原生库/TLS 异常；而在构建机用系统 JDK 启动相同 jar 正常。

**典型特征**（以实际堆栈为准，逐条对应 §5.3 模块列表）：

| 特征 | 可能缺失的模块 | 处理 |
|---|---|---|
| `NoClassDefFoundError: javax/naming/...`、Hikari/JNDI 相关类型错误 | `java.naming` | 按基线 §11 固定列表重新 jlink，不手工补 jar |
| `NoClassDefFoundError: java/lang/management/...` | `java.management` | 同上 |
| `NoClassDefFoundError: java/sql/...`、`SQLException` 类加载失败、`/health` 的 `db` 不可用 | `java.sql` | 同上 |
| `NoClassDefFoundError: java/net/http/HttpClient`、供应商请求异常 | `java.net.http` | 同上 |
| `SSLHandshakeException`、`NoSuchAlgorithmException: EC`、HTTPS 供应商全部失败 | `jdk.crypto.ec` | 同上 |
| `IllegalAccessError`/`UnsatisfiedLinkError`（JNA/Unsafe） | `jdk.unsupported` | 同上 |
| 日志/认证相关类缺失 | `java.logging`、`java.security.jgss` | 同上 |

**处理**：

1. **不要**在安装目录手工往 `runtime/` 里塞 jar/模块（不可持续、破坏可复现性）；
2. 回到构建机，用 §5.3 的完整 jlink 命令重建 `build/jre`，重跑 §5.5 验证；
3. 重跑 §4.7 打包并重新冒烟；
4. 若经评估确需扩展模块列表 → 新增 ADR（基线 §14）并同步基线 §11、本文与 ELECTRON.md，禁止未经登记私自加模块；
5. jlink 持续失败时按 §5.6 回退完整 JRE 出包，并在发布记录标注。

**验证**：用内置 java 启动 + `/health` 200 + 供应商连通性测试通过（§5.5）。

### 10.9 DPI 缩放

**现象**：125%/150% 缩放下文字/图标发虚；悬浮窗尺寸/位置异常；点击位置偏移；多显示器切换后窗口错位。

**处理**（与 DEVELOPMENT.md §9.10 一致）：

1. 检查 Windows 显示缩放设置，确认不是故意设置异常缩放；
2. 布局用相对单位/CSS 变量，不写死物理像素（设计补充：UI 侧遵循 ELECTRON.md/前端约定）；
3. 窗口几何异常：退出应用后删除 `%APPDATA%\InterviewCopilot\window-state.json`（只丢窗口位置）；
4. 更新显卡驱动；记录缩放比例、分辨率、显示器数量反馈给悬浮窗相关任务；
5. **验证**：100%/125%/150% 下主窗口（1280×820，最小 1024×680）与悬浮窗可正常显示/拖拽/缩放。

### 10.10 Windows 10 兼容性

**事实**：基线的实测环境为 Windows 11 专业版 10.0.26300（基线 §1），V0.1 的验收与发布记录只声明 **Windows 11 x64**；Windows 10 22H2 x64 **未列入 V0.1 验收矩阵**。

**处理口径**：

- 用户为 Win10 时，可说明"V0.1 只在 Windows 11 上完成验收，Win10 未列入支持矩阵"；如试用则按本文故障排查；
- 收集 Win10 上的 `main.log`/`server.log` 与系统版本（`winver`）、DPI、是否安装运行库等信息，作为后续兼容性评估输入；
- **不得**在发布说明中声称"支持 Win10"或"Win10 已验证"（与基线冲突）；若后续决定支持，需要单独 ADR、补验收矩阵并更新本文；
- Electron/NSIS 产物的实际可运行范围以实测为准，不以推测替代验证。

### 10.11 其他常见问题

| 现象 | 处理 |
|---|---|
| 安装包文件名/大小异常、哈希不符 | 重新获取；以发布记录哈希为准；不要运行不符的安装包 |
| 第二次启动没反应/窗口不弹 | 单实例锁生效，已有实例被聚焦，属预期（基线 §4） |
| 安装后找不到图标/版本信息 | 若构建时用了 `signAndEditExecutable=false`，属已知取舍（§7.5）；重新构建并启用开发者模式可恢复 |
| 下载 Electron/NSIS 超时 | 只改下载源（`ELECTRON_MIRROR`/`ELECTRON_BUILDER_BINARIES_MIRROR`），不改锁版与 integrity（DEVELOPMENT.md §9.6） |
| 构建报文件占用 `EPERM` | 关闭占用进程（应用/编辑器/杀软扫描）后重试 |
| 磁盘满导致打包失败 | 清理 `build/`、`dist/`、旧 `node_modules`，确保 ≥10 GB（§3.1） |
| 应用启动正常但 AI 请求失败 | 属运行期网络/供应商问题（非部署问题），按 API.md 错误码与 AI-INTEGRATION.md 排查 |
| `npm` 报 "npm.ps1 cannot be loaded because running scripts is disabled" | PS 5.1 执行策略为 Restricted：`Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`，或本次会话统一改用 `npm.cmd`（§3.2） |

---

## 11. 分发与支持

### 11.1 内网分发

V0.1 无自动更新，采用**手动分发 + 人工升级**：

1. **制品归档**：每次发布保留"安装包 + `SHA256SUMS.txt` + `BUILD-INFO.txt` + 发布说明 + `CHANGELOG` 对应条目"的成套归档；
2. **渠道**：内网共享盘/内网制品库/公司 Git 的 Release 附件（设计补充：具体渠道由团队确定）；不通过公开网盘、即时通讯工具随意转发；
3. **版本保留策略**：分发端至少保留当前版本与上一版本（N-1）安装包，用于快速回滚（§8.6）；
4. **安装指引**：随包提供简洁说明（系统要求、SmartScreen 处理、SHA-256 校验、数据目录位置、日志位置）；
5. **权限**：安装包按用户安装、无需管理员；分发渠道需保证文件完整性（传输后再次核对哈希）。

> 设计补充：内网分发不改变产品范围；不得借分发渠道传播任何"规避监考/对抗录屏"类工具或配置（产品红线）。

### 11.2 用户支持与日志收集

用户反馈问题时，按以下信息包收集（设计补充）：

1. **基本信息**：安装包版本（`InterviewCopilot-0.1.0-x64-setup.exe`）、Windows 版本（`winver`）、系统架构、安装目录、数据目录；
2. **现象**：发生时间、复现步骤、是否稳定复现、界面截图（注意遮挡隐私内容）；
3. **日志**：

```powershell
$ts = Get-Date -Format 'yyyyMMdd-HHmmss'
$dst = Join-Path $env:USERPROFILE "Desktop\ICP-logs-$ts.zip"
Compress-Archive -Path "$env:APPDATA\InterviewCopilot\logs\*" -DestinationPath $dst -Force
Write-Host "日志包：$dst"
```

4. **环境**：是否开启系统代理/VPN、安全软件名称、DPI 缩放、是否多显示器、是否企业域/组策略限制；
5. **哈希**：安装包 SHA-256（判断与发布版本是否一致）。

处理约定：

- 先核对哈希与版本，排除"非发布件"问题；
- 日志默认不含提示词/回答内容（`privacy.logPromptContent=false`），但仍需提醒用户检查后提供，避免附带隐私信息；
- 涉及凭据、令牌、密钥的内容一律不要求用户提供，也不得写入工单/聊天记录；
- 无法定位时按 §10 顺序排查并升级给对应模块负责人。

### 11.3 回滚与热修

- **用户侧回滚**：按 §8.6（卸载/覆盖装旧版 + 数据备份恢复）；
- **热修（hotfix）**：发布 `0.1.x` 补丁版本，重新走 §4 流水线与 §9 检查单（冒烟可聚焦受影响链路，但安装/启动/退出与哈希校验必须完整）；
  - 不含数据库迁移的补丁：用户可直接覆盖安装，数据不动；
  - 含数据库迁移的补丁：必须提醒用户升级前备份；回滚需要备份恢复（Flyway 无自动回滚）；
- **撤回**：已分发的问题版本在发布记录中标"已撤回"，并通知已安装用户回滚；
- **不做的事**：不通过自动更新通道推送（V0.1 无自动更新）；不远程修改用户机器上的程序文件；不提供"隐藏式"修复。

### 11.4 版本历史

| 版本 | 计划/实际日期 | 类型 | 摘要 | 构建号 | git commit | JRE 模式 | 安装包 SHA-256 | 状态 |
|---|---|---|---|---|---|---|---|---|
| 0.1.0 | 待发布（发布时回填） | 首次发布 | V0.1：问答/供应商与模型/历史/悬浮窗/本地安全基线 | 待回填 | 待回填 | `jlink`（或 `full-fallback`，以 §5 记录为准） | 待回填（发布时由 §4.8 生成） | 计划中 |

> 说明：本表在发布动作完成前不得填写虚构的日期/哈希/commit；发布时按 §9.5 回填，并将上一版本状态保留（不删除历史行）。V0.1 之前无已发布版本，故本表自 0.1.0 起。

---

## 12. 与其他文档的引用关系

本文只负责"构建、打包、安装、升级、回滚、分发、排障"；开发与测试细节以对应文档为准，避免重复与漂移：

| 文档 | 与本文的关系 | 本文引用/不重复的内容 |
|---|---|---|
| `docs/DEVELOPMENT.md` | 开发侧权威：环境要求（§1）、首次搭建与脚本（§2、§4）、构建命令（§2.6）、Windows 常见问题（§9.7 winCodeSign、§9.8 jlink、§9.2 Java、§9.6 下载源） | 本文 §3 只列"发布构建机"前置；§4 只给发布流水线视角的等价命令；排障细节引用其 §9 |
| `docs/TEST-PLAN.md` | 测试侧权威：测试金字塔、用例编号（UT/IT/E2E-xxx）、覆盖率目标、验收测试清单、缺陷分级 | 本文 §9.3 冒烟只引用其验收清单与用例编号，不重复用例步骤；冒烟脚本 `scripts/smoke.ps1`（TASK-013）的详细用法以其为准 |
| `docs/ELECTRON.md` | `electron-builder.yml` 完整示例（§14.1）、生产资源路径（§5.1）、安装包结构（§14.2）、未签名说明（§14.3） | 本文 §6 给发布视角的结构与映射表；配置逐字以 ELECTRON.md §14.1 为准 |
| `docs/SECURITY.md` | 供应链安全（lock/`npm ci`/不签名风险）、凭据与日志脱敏、产品红线 | 本文 §7 签名策略、§10.2/§10.6 排障与 SECURITY.md 保持一致；安全验收以 SECURITY.md 为准 |
| `docs/ARCHITECTURE.md` | 运行拓扑（Electron 主进程 + Java 子进程）、端口/令牌/健康检查/退出顺序 | 本文 §8.3 的用户可见行为引用其流程，不重复设计说明 |
| `docs/API.md` | `/api/v1/health` 响应字段、`/api/v1/admin/shutdown`、错误码（含 `DB_MIGRATION_FAILED`） | 本文 §5.5/§10.4/§10.5 的健康检查与错误码引用其契约 |
| `docs/DATABASE.md` | Flyway 配置（`validate-on-migrate=true`、`clean-disabled=true`）、WAL 与备份三件套、迁移策略 | 本文 §8.4/§8.5/§8.6/§10.5 的升级/回滚/迁移排障引用其说明 |
| `docs/PRD.md` | 产品范围与红线、V0.1 验收标准 | 本文 §1.3 明确发布非目标与红线 |
| `CHANGELOG.md` | 版本变更记录的正式载体 | 本文 §2.5 规定其格式与发布回填要求 |
| `TASK-PLAN.md` | 打包/发布相关任务落点（TASK-012 打包骨架、TASK-013 冒烟/校验脚本、Sprint 4 发布收口） | 本文所述脚本与检查单的落地任务以其为准 |

一致性约定：

- 版本矩阵（Electron 45.5.0、electron-vite 6.0.0、electron-builder 26.18.0、Boot 3.5.16、Temurin 21.0.12.1 等）以基线 §2 为准，本文不另立版本；
- 根脚本组合语义（`build` **仅** electron-vite；`build:installer` = `build:server` → `build:jre` → `build` → electron-builder；执行前清空 `apps/server/target/`、`build/`、`dist/`、`apps/desktop/out/`）以基线 §11（ADR-020）为准，并与 DEVELOPMENT.md §2.6/§4 一致；
- 凭据降级语义以基线 §9.2（ADR-019）为准：CredMan 写入失败默认不保存，用户明确确认后才降级 DPAPI 并持续展示"降级存储"；
- 数据目录/端口/环境变量/错误码与基线 §4/§7/§9 一致；发现冲突先改基线 ADR，再同步本文与相关文档；
- 本文不重复 DEVELOPMENT.md 的日常开发命令与 TEST-PLAN.md 的用例细节，避免"两处维护、必然漂移"。

---

## 附：设计补充与待定项索引

| 补充/待定项 | 位置 | 待定稿任务 |
|---|---|---|
| `build:installer` 是否内置步骤 0 清理（ADR-020 要求执行前清理）与脚本退出码约定 | §4.9 | TASK-012 |
| `check-env.ps1` 增加执行策略/`npm.cmd` 可用性检查（建议 E16） | §3.2 | TASK-004 |
| `dist\BUILD-INFO.txt`、`dist\SHA256SUMS.txt` 的生成方式与字段 | §2.4、§4.8 | TASK-012 |
| JRE 可选独立归档（`jre-*-win-x64.zip`）是否交付 | §1.2、§4.8 | 发布决策（TASK-012） |
| 构建号格式（`git rev-list --count`）与记录载体 | §2.4 | TASK-012 |
| 安装目录/开始菜单/桌面快捷方式在目标机的最终表现 | §6.2、§8.2 | TASK-012 实测回填 |
| 未签名安装包的用户引导文案（发布说明模板） | §7.2、§9.4 | Sprint 4 文档收口 |
| 冒烟脚本 `smoke.ps1` 的覆盖范围与人工检查项边界 | §9.3 | TASK-013 / TEST-PLAN.md |
| Windows 10 是否进入支持矩阵 | §10.10 | 后续 ADR（若需要） |
| 内网分发渠道与 N-1 保留策略 | §11.1 | 发布决策 |
| 未来代码签名证书方案（V0.2+） | §7.4 | 后续 ADR |

---

## 验收自检清单

> 本清单用于本文的自检与评审；打勾表示已核对文本，**不代表**已运行构建或已发布。

- [ ] 文档头包含版本、日期、状态、维护人、读者、事实来源、关联文档与"未执行"声明；
- [ ] §0 关键事实与基线 §11 一致：`appId=com.interviewcopilot.desktop`、`productName=Interview Copilot`、`artifactName=InterviewCopilot-${version}-${arch}-setup.${ext}`、NSIS 非一键/`perMachine=false`/允许改目录/桌面+开始菜单快捷方式/`deleteAppDataOnUninstall=false`；
- [ ] §1 交付物覆盖安装包、jar、JRE、SHA-256、CHANGELOG、文档，并明确 V0.1 非目标（不签名/无自动更新/仅 Windows）；
- [ ] §2 版本策略：`0.1.0`、三处版本号一致（根 `package.json` / `apps/desktop/package.json` / `apps/server/pom.xml`）、构建号与 git commit 记录方式、CHANGELOG 规范；
- [ ] §3 构建机要求与前置检查可执行（工具链版本、锁文件、git 干净、磁盘、PowerShell 执行策略/`npm.cmd`、发布产物目录已清空）；
- [ ] §4 流水线步骤完整：clean → `npm ci` → `build:server` → `build:jre` → `build`（electron-vite，main/preload/renderer）→ `electron-builder --win nsis`，`npm run build:installer` 的等价展开与基线 §11（ADR-020：build 仅前端；build:installer = server→jre→build→builder；执行前清理）一致，并覆盖产物清单与 SHA-256；
- [ ] §5 内置 JRE：jlink 模块列表逐字为 `java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss,java.xml,java.desktop,java.instrument,java.xml,java.desktop,java.instrument`，参数逐字为 `--strip-debug --no-header-files --no-man-pages --compress=2`，含体积预期、内置 java 启动 jar + `/health` 验证、完整 JRE 回退、Temurin jmods 前置；
- [ ] §6 安装包结构：`dist/`、asar 内容、`extraResources`（`server/app.jar`、`runtime/**`）、NSIS 参数、`InterviewCopilot-0.1.0-x64-setup.exe` 示例；
- [ ] §7 签名策略：V0.1 不签名、SmartScreen 提示与用户引导（不引导关闭安全策略）、未来签名预留、winCodeSign 符号链接失败处理（开发者模式优先，`signAndEditExecutable=false` 取舍）；
- [ ] §8 安装/首次启动/升级/回滚/卸载：数据目录 `%APPDATA%\InterviewCopilot`（data/logs/window-state.json）、升级 Flyway 自动迁移、回滚=重装旧版+备份恢复（Flyway 无自动回滚）、卸载保留数据与彻底清理；
- [ ] §9 发布检查单：构建前置、产物校验、冒烟（安装→启动→健康→提问流式→历史→悬浮窗→退出无残留）、文档版本、SHA-256、git tag；
- [ ] §10 故障排查覆盖：杀软拦截、启动黑屏、Java 子进程失败（日志位置与关键行）、迁移失败、CredMan 失败、端口占用、JRE 模块缺失、DPI、Win10 兼容；
- [ ] §11 分发与支持：内网分发、日志收集指引、回滚与热修、版本历史表（未回填项标注"待回填"，无虚构）；
- [ ] §12 与 DEVELOPMENT.md / TEST-PLAN.md 等文档的引用关系明确，不重复其内容；
- [ ] 全文未声称"已构建/已安装/已发布/已验证"，所有结果为预期或待回填；
- [ ] 未与基线冲突：构建命令、jlink 模块与参数、electron-builder 配置、数据目录、未签名策略均引用基线 §11；基线未覆盖处均以 `> 设计补充：` 标注；
- [ ] 未创建或修改除 `docs/DEPLOYMENT.md` 以外的任何文件；未写代码/测试/构建；
- [ ] 中文表述，行数 ≥450，命令/表格/清单可直接照做。

---

## 附录 A：安装 / 卸载 / 升级实测记录（TASK-058，2026-12-03）

> 环境：Windows 11（10.0.26300），普通用户（非管理员），安装包 `InterviewCopilot-0.1.0-x64-setup.exe`。
> **Windows 10 21H2 未实测**（本机不可得），见 §A.5 与 TASK-PLAN §12 风险。

### A.1 安装（静默 `/S`，等价于向导默认选择）

| 检查项 | 预期 | 实测 |
|---|---|---|
| 安装退出码 | 0 | **0**（约 10–15 s） |
| 安装目录 | `%LOCALAPPDATA%\Programs\Interview Copilot` | ✅ 存在（未要求管理员权限） |
| `resources\server\app.jar` | 存在 | ✅ |
| `resources\runtime\bin\java.exe` | 存在 | ✅ |
| `resources\app.asar` | 存在（1.81 MB） | ✅ |
| 版本信息 | 文件版本 0.1.0 / 产品名 Interview Copilot | ✅ |
| 桌面快捷方式 | 创建 | ✅ |
| 开始菜单快捷方式 | 创建 | ✅ |
| 卸载注册项 | HKCU 下 `DisplayName=Interview Copilot 0.1.0` | ✅（`perMachine=false` 生效） |

### A.2 首次启动

| 检查项 | 预期 | 实测 |
|---|---|---|
| 主窗口出现 | 标题 `Interview Copilot` | ✅ |
| 启动画面 | 本地 `splash.html`，无远程请求 | ✅（TASK-052 E2E 断言全 `file://`） |
| `GET /health` | `{success:true,data:{status:"UP",db:"UP"}}` | ✅ 200 |
| 数据目录 | `%APPDATA%\InterviewCopilot`（DB/日志/窗口状态） | ✅ |
| 托盘 / 快捷键 / 主题 | 正常初始化 | ✅（`main.log` 记录 tray created=true、shortcuts applied） |
| 关闭后残留 | 无本应用进程、端口释放 | ✅ |

### A.3 卸载（静默 `/S`）

| 检查项 | 预期 | 实测 |
|---|---|---|
| 卸载退出码 | 0 | **0**（约 5 s） |
| 安装目录 | 移除 | ✅ 不存在 |
| 桌面 / 开始菜单快捷方式 | 移除 | ✅ |
| HKCU 卸载注册项 | 移除 | ✅ |
| `%APPDATA%\InterviewCopilot` | **保留** | ✅ DB 哈希与卸载前**完全一致**（`0994e6a0bdbddd19…`） |
| 日志 / 窗口状态 | 保留 | ✅ |

### A.4 覆盖安装（同版本）与"回滚"语义

| 场景 | 步骤 | 实测 |
|---|---|---|
| 覆盖安装同版本 | 对已安装实例再次运行安装包 `/S` | ✅ exit 0；文件更新；`%APPDATA%` 数据与用户标记文件**未被覆盖** |
| 卸载后重装 | 卸载 → 重装 → 启动 | ✅ 启动正常、`/health` 200、DB 内容不变（历史与设置恢复） |
| 回滚到旧版本（V0.1 语义） | 卸载当前版 → 安装旧版安装包 → 数据目录不变 | V0.1 **无自动更新**，回滚即"保留数据目录重装旧包"；本次以"同版本覆盖 + 卸载重装"验证了数据兼容路径。**未实测真正的跨版本回滚**（无历史版本安装包） |

### A.5 未验证项（明确声明）

1. **Windows 10 21H2**：本机为 Windows 11，**未实测**；不得据此宣称 Win10 已验证。
2. **安装向导的图形交互**（自定义目录、勾选"立即运行"）：本次用 `/S` 静默安装，向导 UI 未逐屏点击验证；`allowToChangeInstallationDirectory: true` 仅由配置保证。
3. **SmartScreen 实际拦截弹窗**：本机策略未拦截未签名包（可能因 SmartScreen 对该文件尚未建立信誉或策略放宽），**未观察到提示**；因此"更多信息 → 仍要运行"的路径**未实测**，仅按 ADR-011 与通用行为在 §7 说明。
4. **跨版本回滚**：无历史安装包，未实测。

### A.6 安装包校验方法（给用户）

```powershell
# 1) 计算下载文件的 SHA-256
Get-FileHash .\InterviewCopilot-0.1.0-x64-setup.exe -Algorithm SHA256

# 2) 与发布方提供的 SHA256SUMS.txt 比对（本版本为构建时生成，随包发布）
Get-Content .\SHA256SUMS.txt
```

本次构建产物：`InterviewCopilot-0.1.0-x64-setup.exe`（186.3 MB），
SHA-256 `d99cefcecf7bcd10ce2c20a1ab1e10769efbafe0614994d8e03fd349a1f0ad7f`。