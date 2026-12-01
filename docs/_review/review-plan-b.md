# docs 审查报告（B 组）：DEVELOPMENT.md × DEPLOYMENT.md（对照 _design-baseline.md）

| 项目 | 内容 |
|---|---|
| 审查对象 | `docs/DEVELOPMENT.md`（981 行）、`docs/DEPLOYMENT.md`（1367 行） |
| 唯一事实来源 | `docs/_design-baseline.md`（558 行，v0.1.0，2026-11-30）；已精读 §1、§2、§3、§11、§13，并按需回查 §4/§6/§7/§9/§14 |
| 审查日期 | 2026-11-30 |
| 审查范围 | A 基线一致性、B 两文档之间、C 可执行性、D 真实性；不审其他 10 份文档 |
| 方法 | 先 grep 定位、后定点精读，未全文逐行通读；行数用 `[System.IO.File]::ReadAllLines` 统计（规避 PS 5.1 读 UTF-8 无 BOM 的行数误报）；本机只读复核工具链与执行策略；未修改任何被审文件 |
| 结论 | **FAIL**（需修订后复核）：P0 = 0，P1 = 4，P2 = 4 |

## 1. 结论

**FAIL**。两文档整体质量高：产物路径、根脚本名、`ICP_*`、数据目录、端口 18765 + 回退、版本矩阵、jlink 9 模块与参数、electron-builder 关键字段、未签名策略、npm workspaces 均与基线一致，且**未发现**任何"已构建/已发布/已测试通过"的虚构结论（回填项均已标注）。但存在 4 项 P1：根脚本 `build`/`build:installer` 组合语义两文互斥；声称 `target/` 由 Maven `clean` 清理但流水线从未执行 clean；凭据降级 DPAPI 表述弱化基线 ADR-019 的"用户明确确认"前置；实测 PowerShell 5.1 默认 Restricted 下 `npm` 无法执行而文档未纳入前置与自检。另有 4 项 P2（构建顺序三处不一致、mvn/Wrapper 写法不统一、SHA256SUMS 的 CRLF 问题、引用不精确）。修正 P1 后可复核转 PASS。

## 2. 问题表

| 编号 | 级别 | 文件:行号 | 问题描述 | 依据 | 建议修复 |
|---|---|---|---|---|---|
| C-01 | **P1** | DEVELOPMENT.md:206-207、212、360、363；DEPLOYMENT.md:373、430-431、438-441、452、456 | 同一根脚本两种互斥语义。DEVELOPMENT 定义 `build` = `build:server`→`build:jre`→`electron-vite build`，且 §2.6 先跑 `build` 再跑 `build:installer`（暗示 installer 只打包）；DEPLOYMENT §4.9 把 `build` 展开为"第 4 步 electron-vite build"（前 2/3 步已单独执行 server/jre），又称 `build:installer` 为"一次成包命令/完整发布命令"，但 §4.7 明确要求步骤 2/3/4 产物先存在。按 DEVELOPMENT 实现，DEPLOYMENT 的等价展开会重复构建 server/jre；按 DEPLOYMENT 实现，DEVELOPMENT §2.6 的两条命令与 `verify` 语义不符。 | 基线 §11:455 只列脚本名、未定义组合；基线 §15 第 12 项要求文档间边界一致；DEPLOYMENT.md:1333 亦将该项列为待定。 | 二选一并两文同步（推荐：`build` = electron-vite only；`build:installer` = `build:server`→`build:jre`→`build`→electron-builder）；在基线 §11 增补一句组合语义后回填两文与附录索引。 |
| C-02 | **P1** | DEPLOYMENT.md:259、277-278、282、303-315、325-326、676 | 声称清理 `target/` 但从未执行。步骤 0 的 mermaid 写"清理 build/ dist/ out/ target/"，§4.2 实际只删 `build`、`dist`、`apps/desktop/out`；§4.2 称"后端 target/ 由 Maven clean 负责（§4.4）"，但 §4.4 两条命令均为 `package`（无 `clean`）。target/ 残留的旧 class、已删除的 mapper XML 会被打进 fat jar（§4.4 产物即安装包 `extraResources` 的来源，:676），发布物可能含已删除代码，"从干净仓库出包"的可复现承诺（:53、:464）落空。 | 基线 §11:456 权威命令为 `mvn -f apps/server/pom.xml -DskipTests package`（亦无 clean），文档不得声称已有 clean；基线 §11:461 要求发布可复现。 | 步骤 0 增加 `Remove-Item -Recurse -Force .\apps\server\target -ErrorAction SilentlyContinue`（不改基线命令）；或经 ADR 将基线命令改为 `clean package` 并同步根脚本；同时修正 mermaid 与 §4.2 措辞。 |
| C-03 | **P1** | DEPLOYMENT.md:1148、1156（另 1036）；DEVELOPMENT.md:780、782 | 凭据降级语义与基线冲突。两文写"应用按基线 §9.2 **会自动降级 DPAPI**：写入 `secrets/<providerCode>.bin`"，把降级描述为默认行为；而基线 §9.2:429 已明确"写入失败时**默认不保存**，仅在用户**明确确认**后降级 DPAPI，并在设置页**持续展示**'降级存储'状态"（ADR-019 同义）。照文档实现会得到静默降级，削弱密钥保护。 | 基线 §9 第 2 条（:429，已按 ADR-019 收紧）；基线 §14 ADR-019（:541）及其备注"SECURITY/AI-INTEGRATION 已按此对齐"。 | 统一改为"默认不保存并提示失败；用户明确确认后才降级 DPAPI 并持续显示'降级存储'状态"；同步 DEPLOYMENT §8.4:852、§10.6 与 DEVELOPMENT §1.5:109、§9.5。 |
| C-04 | **P1** | DEVELOPMENT.md:149-153、178-181、187、832、886-902；DEPLOYMENT.md:211-236、291 | PowerShell 5.1 执行策略未纳入前置与自检，实测首次搭建命令失败。文档以 PS 5.1 为执行环境并直接给 `npm install`、`npm run check:env`、`npm run dev`；实测本机 `Get-ExecutionPolicy -List` 全 Undefined（默认 Restricted），PS 5.1 执行 `npm -v` 报 "npm.ps1 cannot be loaded because running scripts is disabled"，仅 `npm.cmd -v` 可用（11.16.0）。`check-env.ps1` E01–E15（:886-902）无该检查，`Set-ExecutionPolicy` 仅在 §9.11"路径含中文/空格"下顺带一句（:832）。 | 基线 §1:32（PowerShell 5.1.26100）；基线 §13:510 要求 DEVELOPMENT 覆盖"Windows 特有坑"；本机实测证据见 §5。 | §1.3/§2 前置加入 `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`，或全部命令统一写 `npm.cmd run ...`；`check-env.ps1` 增加 E16 执行策略检查；§9.11 保留并回链。 |
| C-05 | **P2** | DEPLOYMENT.md:258-269、303、331、349、362、438-441、1355 | 构建顺序四处不一致，且 mermaid 依赖错误：①:258-269 为 `npm ci`→jar、`npm ci`→electron-vite 并行，再 jar→jlink（把 jlink 画成依赖后端 jar）；②§4.4–§4.7 步骤顺序为 jar→electron-vite→jre→builder；③§4.9 展开（:438-441）为 server→jre→electron-vite；④验收清单（:1355）又是 clean→npm ci→mvnw→electron-vite→jlink。jlink 实际只依赖 JDK jmods，与 jar 无依赖关系。 | 基线 §11:457（jlink 仅依赖 Temurin jmods）；基线 §11:461 要求流水线可复现。 | 统一为「npm ci → build:server → build:jre → electron-vite build → electron-builder → SHA-256」，修正 mermaid 依赖边与 §4.9/§9 验收清单顺序。 |
| C-06 | **P2** | DEVELOPMENT.md:173、190、210、359、361；DEPLOYMENT.md:260、309-310、312-314 | `mvn` 与 Maven Wrapper 写法不统一，且 `dev` 展开缺 `-f`/工作目录。DEVELOPMENT:173 称根脚本"统一通过 build:server 调用 Wrapper、不要在仓库根执行 mvn"，但 :210/:361 将 build:server 展开为裸 `mvn -f apps/server/pom.xml ...`；:190/:359 将 `npm run dev` 展开为 `mvn -DskipTests package`（无 `-f`、未说明 cwd），照字面在仓库根执行会因"无 pom.xml"失败。DEPLOYMENT 同时给裸 mvn（写法 A）与 mvnw（写法 B），但未声明 `mvn` 是否在 PATH（实测在 PATH：`C:\Users\Lenovo\.workbuddy-ai\...\apache-maven-3.10.0\bin\mvn.cmd`）。 | 基线 §11:456 权威命令含 `-f apps/server/pom.xml`；基线 §1:34 "仓库提交 mvnw"、§2.3:109 不要求全局 Maven，两处需在文档中闭合。 | 统一为 `mvn.cmd -f apps/server/pom.xml -DskipTests package`（或 `apps/server\mvnw.cmd -f pom.xml package`）；§1.3/§2.3 明确前置与二选一；修正 :173 措辞并为 `dev` 内部命令补 `-f`。 |
| C-07 | **P2** | DEPLOYMENT.md:405-409、414-417 | `SHA256SUMS.txt` 标称"sha256sum 兼容格式"，但 PS 5.1 `Set-Content -Encoding ASCII` 写出 CRLF；GNU `sha256sum -c` 会把 `\r` 计入文件名，在 Git Bash/WSL/Linux 上可能全部校验失败，与"兼容"声明不符。 | §4.8 自称兼容 sha256sum；§7.3 将 SHA-256 作为无签名下的主要信任手段（:757）。 | 以 LF 写入（`[IO.File]::WriteAllText($p, (($lines -join "`n") + "`n"))`），或改写说明为"仅 Windows 手工比对"并给出 PowerShell 校验脚本。 |
| C-08 | **P2** | DEVELOPMENT.md:190 | 引用不精确：写"行为（基线 §4 / §11）"，但基线 §11 只列根脚本名，`dev` 的内部行为定义在基线 §4:207；核对时易误判为 §11 已定义 `dev`。 | 基线 §4:207、§11:455。 | 改为"（基线 §4）"。 |

## 3. A–D 核对表

| 维度 | 结论 | 关键证据 / 说明 |
|---|---|---|
| **A 一致性** | 基本通过（1 项冲突） | 产物路径 jar/`build/jre`/`dist/`/`apps/desktop/out` 全部命中（DEVELOPMENT:194、210-213；DEPLOYMENT:59-61、321、340-342、676-687）；根脚本 11 个逐字一致（DEVELOPMENT:354、358-370；DEPLOYMENT:423、425-432），扩展 `test:e2e`/`format` 已标设计补充；`ICP_*` 六项与基线 §4:203 一致（DEVELOPMENT:110；DEPLOYMENT:831、1108-1110）；数据目录 prod `%APPDATA%\InterviewCopilot` / dev `-dev` 及 data/logs/window-state/secrets 结构一致；端口 18765 + 18766–18774（10 次）一致；版本矩阵逐项对比基线 §2（Electron 45.5.0、electron-builder 26.18.0、electron-vite 6.0.0、Vite 8.4.0、Vue 3.5.46、TS 5.9.3、Tailwind 3.4.19、ESLint 9.39.5、Boot 3.5.16、MyBatis 3.0.5、Flyway 11.7.2、sqlite-jdbc 3.49.1.0、JNA 5.19.1）无偏差；jlink 9 模块与 `--strip-debug --no-header-files --no-man-pages --compress=2` 两文逐字一致（DEVELOPMENT:811；DEPLOYMENT:498-503）；electron-builder 的 appId/productName/artifactName/NSIS 6 项/extraResources/asar 一致；未签名策略一致；npm workspaces（非 pnpm）一致。**冲突项：C-03（基线 ADR-019 安全语义）、C-08（引用）。** |
| **B 两文档之间** | 不通过 | 启动顺序一致（DEVELOPMENT:196；DEPLOYMENT:825-837，均按基线 §4）；jlink 前置表述一致（须 Temurin 完整 JDK 含 jmods：DEVELOPMENT:95、211、811；DEPLOYMENT:357、474-486）；版本号三处一致（DEVELOPMENT:214；DEPLOYMENT:91-110、955）；Windows 常见问题**未**虚构 pnpm/VS Build Tools 可用（两文均明确未安装，DEVELOPMENT:27、29、93-94；DEPLOYMENT:201、203）。**不通过项：构建/打包顺序（C-01、C-05）、dev 命令写法（C-06）、漏执行策略（C-04）。** |
| **C 可执行性** | 不通过 | `npm ci`/`npm install` 流程成立（lock 提交后）；`apps/server/mvnw`、`scripts/*.ps1`、`electron-builder.yml` 均在基线 §3 目标结构中，**无引用不存在文件**；jlink 路径引号正确，本机实测 `$JAVA_HOME\jmods` 存在、`jlink --version` = 21.0.12.1；PS 5.1 下 `Get-NetTCPConnection`、`curl.exe`、`Compress-Archive`、`Get-FileHash` 均可用。**不通过项：C-02（清理/可复现）、C-04（执行策略）、C-06（mvn 展开）、C-07（哈希文件格式）。** |
| **D 真实性** | 通过 | 两文均在文首声明"不声称已执行"（DEVELOPMENT:9、11、975；DEPLOYMENT:10、11、1348、1364）；全文 grep 未发现"已构建/已安装/已发布/已验证"类虚构结论；回填项已标注（DEPLOYMENT:1298 "待回填"；其余设计补充标记齐全）；仓库现状描述与实测一致（无 `.git`、目录仅 `docs/`）。 |

## 4. 非阻塞建议

1. DEPLOYMENT:551 注释"64 位十六进制"应为"64 个十六进制字符（32B）"，避免被误读为 64 bit。
2. DEPLOYMENT:1107-1111 排障时用生产数据目录直接启动 jar 会执行 Flyway，jar 版本不匹配时有改库风险；建议先复制 `data/` 到临时目录（含 `-wal`/`-shm`）再启动。
3. 建议根 `package.json` 定稿后由两文互相回链"脚本组合以 package.json 为唯一准绳"（DEPLOYMENT:456 已有，DEVELOPMENT 缺对等表述），并同步基线 §11 备忘。
4. 建议 `check-env.ps1` 增加 npm 可用性（`npm.cmd`）与执行策略检查，与 C-04 一并落地。
5. §4.2/§4.9 修正后，建议在 §9.1 增加"目标产物目录已清空"勾选项，防止 C-02 复发。

## 5. 方法与实测证据（只读，未改动被审文档）

- 行数：`_design-baseline.md` = 558、`DEVELOPMENT.md` = 981、`DEPLOYMENT.md` = 1367（`[System.IO.File]::ReadAllLines`，与 PowerShell 5.1 `Get-Content` 无 BOM 误报无关）。
- 本机复核（2026-11-30，只读）：OS Windows 10.0.26300 x64；PS 5.1.26100.10068；node v24.18.0；npm 11.16.0（`npm.cmd`）；Java 21.0.12.1（`JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\`）；jlink 21.0.12.1；`jmods` 存在；Maven 3.10.0（`mvn.cmd` 在 PATH）；Git 2.53.0.windows.3 且 user 已配置；pnpm 不存在；`cl.exe` 不存在；C: 可用 42.7 GB；当前目录无 `.git`——与基线 §1、两文档 §1.1 表述一致。
- 执行策略证据（C-04）：`Get-ExecutionPolicy -List` 全部 `Undefined`（Windows 客户端默认 Restricted）；PS 5.1 `npm -v` → `SecurityError: npm.ps1 cannot be loaded because running scripts is disabled`；`npm.cmd -v` → `11.16.0`。
- 基线未覆盖项已确认两文均以 `> 设计补充：` 标注；产品红线（录屏隐藏/OCR/键鼠注入等）两文仅以禁止形式出现，无违规。
