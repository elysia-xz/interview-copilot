# docs 复审报告（B 组）：DEVELOPMENT.md × DEPLOYMENT.md

| 项目 | 内容 |
|---|---|
| 复审对象 | `docs/DEVELOPMENT.md`（999 行）、`docs/DEPLOYMENT.md`（1419 行） |
| 复审依据 | `docs/_review/review-plan-b.md`（C-01..C-08）、`docs/_design-baseline.md` §9/§11（含 ADR-019/ADR-020） |
| 复审日期 | 2026-11-30 |
| 方法 | 定位式抽查（Select-String -Encoding UTF8 + .NET ReadAllLines），未通读全文；未修改任何被审文档 |
| 结论 | **PASS**：P0 = 0，P1 = 0；C-01..C-08 全部修复；无回归 |

## 1. 结论

**PASS**。4 项 P1 与 4 项 P2 均已按建议修复，两文档组合语义统一到基线 §11 ADR-020，清理、凭据降级、执行策略、构建顺序、mvn 写法、SHA256SUMS 与引用问题均闭环。仅余 2 处非阻塞措辞建议（见 §4），不影响结论。

## 2. 逐项核对

| 编号 | 原级别 | 修复证据（文件:行号） | 结果 |
|---|---|---|---|
| C-01 | P1 | DEVELOPMENT:216-225、368-377 明确 `build` **仅** electron-vite 三端构建，`build:installer` = `build:server` → `build:jre` → `build` → electron-builder，且执行前清理四目录；DEPLOYMENT:286、457-493、1373 同义，§4.9 展开顺序一致；基线:456 ADR-020 已定义 | PASS |
| C-02 | P1 | DEPLOYMENT:295、473 实含 `Remove-Item -Recurse -Force .\apps\server\target` 等四目录；mermaid:273 首节点为"步骤 0 清理 … target/"；§4.2:302、329 明确"基线命令**不含 `clean`**，不声称执行 clean"；§4.9:472 同步；§9.1:995 有产物目录已清空勾选项 | PASS |
| C-03 | P1 | DEVELOPMENT:110、796-799 改为"默认不保存并提示失败，仅用户明确确认后降级 DPAPI，持续展示'降级存储'（ADR-019），不自动降级"；DEPLOYMENT:889、897、1195-1203、1374 同义，无静默降级表述 | PASS |
| C-04 | P1 | DEVELOPMENT:99、124-131 新增步骤 0 `Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`，受限环境统一 `npm.cmd`；§11:919 新增 E16 执行策略检查（:926 示例输出）；DEPLOYMENT:200、215-227、252 同步，验收:996、排障:1291 已覆盖 | PASS |
| C-05 | P2 | DEPLOYMENT:271-286 mermaid 顺序为 清理→npm ci→build:server→build:jre→build→electron-builder→SHA-256，且删去 jar→jlink 依赖边，:286/:366 明示 jlink 只依赖 jmods；§4.9:468-483 与验收:1407 顺序一致；DEVELOPMENT:368-377 同序 | PASS |
| C-06 | P2 | DEVELOPMENT:183 统一写法（`mvn.cmd -f apps/server/pom.xml -DskipTests package` 或 Wrapper）并声明前置/禁裸 mvn；:200、221、373-375 的 `dev`/`build:server` 展开均带 `-f`；DEPLOYMENT:329-343 二选一及前置说明一致 | PASS |
| C-07 | P2 | DEPLOYMENT:431-441 用 `[IO.File]::WriteAllText(..., LF)` 显式 LF，注释说明 PS 5.1 `Set-Content` 的 CRLF 问题；:444-451 另给 Windows PowerShell 逐字比对脚本，兼容声明成立 | PASS |
| C-08 | P2 | DEVELOPMENT:200 已改为"行为（基线 §4）"，:373 同步；不再出现"§4 / §11"并列表述 | PASS |

## 3. 回归断言（抽查）

- **版本矩阵**：DEVELOPMENT:41-54、73-78 保持 Electron 45.5.0 / electron-builder 26.18.0 / electron-vite 6.0.0 / Vite 8.4.0 / Vue 3.5.46 / TS 5.9.3 / Tailwind 3.4.19 / ESLint 9.39.5 / Boot 3.5.16 / MyBatis 3.0.5 / Flyway 11.7.2 / sqlite-jdbc 3.49.1.0 / JNA 5.19.1；DEPLOYMENT:114、163、378、1372 引用基线 §2，无另立版本。
- **jlink**：9 个模块与 `--strip-debug --no-header-files --no-man-pages --compress=2` 逐字一致（DEVELOPMENT:827；DEPLOYMENT:535-553、1408）。
- **electron-builder**：appId/productName/artifactName/perMachine=false/deleteAppDataOnUninstall=false/extraResources(`server/app.jar`、`runtime/**`)/asar 均有据（DEPLOYMENT:19-33、719-746、760、1403）。
- **端口/签名**：18765 + 18766–18774 回退（DEVELOPMENT:209、514；DEPLOYMENT:1024）一致；未签名策略与 SmartScreen 预期不变（DEVELOPMENT:223；DEPLOYMENT §7）。
- **真实性**：未发现"已构建/已发布/已验证"式虚构结论；文首"不代表已执行"声明保留（DEVELOPMENT:122、993；DEPLOYMENT:5、1400、1416）。
- **行数**：999 / 1419，与复审任务给定一致；两文档均未引入基线外新命令。

## 4. 遗留项（非阻塞，建议后续收口）

1. DEPLOYMENT:1407 自检项以 `clean → npm ci → …` 描述流水线，虽属"步骤 0 清理"的简称，仍建议改为"步骤 0 清理 → `npm ci` → …"，避免与 Maven `clean` 混淆（不影响 C-02 结论）。
2. C-04 的 E16 措辞：DEVELOPMENT:99/919 为"E16 会检查"，DEPLOYMENT:252/1385 仍写"建议增加（TASK-004 落地）"；建议统一为"TASK-004 落地后由 E16 检查"，避免实施时口径不一。
3. `build:installer` 是否在脚本内部内置清理仍标为 TASK-012 待定（DEPLOYMENT:493）；当前已要求发布流程显式执行步骤 0，可接受，建议 TASK-012 定稿后回填。
