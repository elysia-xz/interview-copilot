# 计划组复审报告（review-plan-a 的 C-01..C-13 闭环核验）

> 复审对象：`docs/TASK-PLAN.md`（3095 行）、`docs/TEST-PLAN.md`（846 行，UTF-8 无 BOM）
> 原审查报告：`docs/_review/review-plan-a.md`（93 行，C-01..C-13）
> 复审快照：2026-11-30 15:15；方式：先读问题表，再按条 grep 定位证据 + 脚本核验结构；**未修改任何被审文档**。
> 说明：原报告行号按旧快照（TASK-PLAN 3073 行、TEST-PLAN 807 行），修复后行号已位移，下表按当前行号取证。

## 1. 结论

**PASS**。P0 遗留 **0**，P1 遗留 **0**；C-01..C-13 全部有可定位的修复证据，原报告两项阻断（C-01 P0、C-02 P1）均已关闭。结构无回归：TASK-001..064 连续 64 条、状态全 TODO；TEST-PLAN 四层编号连续。仅余 2 处措辞级 P2/P3 建议（见 §4），不影响通过。

## 2. 逐项核验表

| 编号 | 原级别 | 修复证据位置（当前行号） | 结论 |
|---|---|---|---|
| C-01 | P0 | TASK-PLAN:706（TASK-007 种子数据“**12** 个默认设置项”，并按基线 §6.2 列出 app.theme…tray.enabled 全 12 键）；:1392（TASK-025 验收“**12** 个默认键”）；:1819（设置页回显“12 个默认键”）。全文已无“13 个默认设置/默认键” | PASS |
| C-02 | P1 | TASK-PLAN §4.3:405-423，:410-419 为“前缀 → UT/IT/E2E/ST 范围”映射表（含 :419 `ST-001..ST-034` 行）；:408 指定 TASK-059 落盘 `docs/reports/TEST-MAPPING-0.1.0.md`、TASK-060 复验；TASK-059:2570/2576；TEST-PLAN 新增 §13.4:782-797 登记 E2E-REG/ACCEPT/USER 三段，:780/:794/:796 给出关闭条件 | PASS |
| C-03 | P2 | 报告路径统一：TASK-PLAN:2569/2575/2585 与 TEST-PLAN:26/192/601/604/843/846 均为 `docs/reports/TEST-REPORT-<version>.md`；`test-results/` 仅作 gitignore 原始产物（TASK-PLAN:1967）。执行归属：TEST-PLAN:26/192/604 明确 TASK-059 唯一执行记录入口 | PASS（措辞残留见 §4.1） |
| C-04 | P2 | TASK-PLAN:689/712/859/862/1058/1967 全部为 `ICP_DATA_DIR`；全文已无 `ICPC_DATA_DIR` | PASS |
| C-05 | P2 | TASK-PLAN:692 已改为“为 7 张表建立实体与最小 Mapper（Provider/Model/Prompt/Session/Message/Setting/CallLog…）” | PASS |
| C-06 | P2 | TASK-PLAN:472 `.gitignore` 含 `dist/`；:480 明确“`dist/` 为构建产物…**不创建** `dist/.gitkeep`”，仅根级/子包 `.gitkeep` | PASS |
| C-07 | P2 | 全文已无 `E2E-EMPTY`；原场景改挂已登记流程码 `E2E-UI-002`（TASK-PLAN:2444，UI 流程码见 §4.2:388） | PASS |
| C-08 | P2 | TEST-PLAN:827 自检改为“以基线版本号 v0.1.0 与章节为准”，删除“555 行”；全文无 `555 行` | PASS |
| C-09 | P2 | TEST-PLAN:504 ST-030 改为“全库检索基线 **§0 产品红线** + **§9 第 8 条**关键词；检查窗口可见性”，不再引用不存在的 §12.2 | PASS |
| C-10 | P2 | TEST-PLAN:599 Playwright 报告改为“以 **TASK-042** 配置为准” | PASS |
| C-11 | P2 | TEST-PLAN:20 执行依据、:26/192 归属、:601/604 报告入口均补入 **TASK-059** | PASS |
| C-12 | P2 | TEST-PLAN §3.1:206 TypeScript 5.9.3、:209 Tailwind 3.4.19、:212 MyBatis 3.0.5、:216 ESLint 9.39.5，并覆盖 Vue/Vite/Electron/Boot/JDK/Node/Flyway 等；:222 声明完整矩阵仍以基线 §2 为准 | PASS |
| C-13 | P2 | TASK-PLAN:2600 需求描述、:2605 复验步骤、:2611 只读输入、:2617 验收“`docs/_review/review-*.md` 中 P0/P1 逐条复验，关闭率 100%”；TASK-064:2729/2743 归档同步 | PASS |

## 3. 回归断言（结构无回归）

| 断言 | 结果 | 证据 |
|---|---|---|
| TASK-001..064 连续、共 64 条、无缺号/重复/065+ | PASS | 脚本解析 `^### TASK-(\d{3})`：64 条，min=001、max=064，缺失 0、重复 0 |
| 64 条“当前状态”全部 TODO | PASS | `- **当前状态**：TODO` 共 64 行，非 TODO 0 条（TODO×64） |
| TEST-PLAN UT 编号连续 | PASS | 表格行 UT-001..UT-069，69 条，无重复/缺号 |
| TEST-PLAN IT 编号连续 | PASS | IT-001..IT-030，30 条，无重复/缺号 |
| TEST-PLAN E2E 编号连续 | PASS | E2E-001..E2E-011，11 条，无重复/缺号 |
| TEST-PLAN ST 编号连续 | PASS | ST-001..ST-034，34 条，无重复/缺号 |
| 被审文档未被本次复审修改 | PASS | 仅新建本报告；TASK-PLAN/TEST-PLAN 未写入 |

## 4. 遗留项（不影响 PASS）

1. **C-03 措辞残留（P3）**：TASK-PLAN:2577 的“修改文件”仍写“`docs/TEST-PLAN.md`（修改：仅补充**执行记录**/已知问题章节）”，与同卡 :2569/:2585 及 TEST-PLAN:26/192 的“只回填状态/已知问题、不混写执行结果”略有出入；建议将“执行记录/已知问题”改为“用例状态/已知问题”。
2. **C-06 表述可再收紧（P3）**：TASK-PLAN:471 列举 `dist` 时仍带“空目录用 `.gitkeep` 占位”的通用句，虽被 :480 的显式排除覆盖，仍建议在 :471 补“（dist 除外）”以免误读。
3. 建议 TASK-060 执行时把本报告作为 `docs/_review/review-*.md` 输入之一，在 CONSISTENCY-REPORT 中登记 C-01..C-13 关闭证据位置（机制已具备，见 TASK-PLAN:2605/2617）。
