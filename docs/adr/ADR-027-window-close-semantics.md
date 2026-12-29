# ADR-027：主窗口关闭语义与悬浮窗/托盘驻留（草案，待决策）

- **状态**：**草案（2026-12-29，未批准、未生效）** —— 本文件仅登记 2026-12-29 工程审查发现的问题与建议决策，**不修改任何既有 ADR、冻结基线或现行行为**。
- **提出日期**：2026-12-29
- **关联**：PRD FR-002、FR-013；ADR-011；TASK-047、TASK-043、TASK-092；`docs/ELECTRON.md` §6.2；`docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md` §2
- **待批准人**：Lead（产品/技术负责人）

## 1. 背景（冲突事实）

| 来源 | 对“关闭主窗口”的规定 |
|---|---|
| `docs/PRD.md:308/315/317/1319`（FR-002 设计补充） | 关闭主窗口**默认退出整个应用**并走完整退出顺序；“不实现关闭到托盘” |
| `docs/TASK-PLAN.md:2151`（TASK-047 任务卡） | “退出”与主窗口关闭语义区分：**主窗口关闭 = 退出整机应用** |
| `docs/ELECTRON.md` §6.2（637、640） | `tray.enabled=true` 时主窗口关闭 `preventDefault()+hide()`、不退出；`window-all-closed` 在 Windows 下不自动退出，仅当 `tray.enabled=false` 且所有窗口关闭才 `app.quit()` |
| **实际代码** `electron/main/windows/main-window.ts:76-97`、`electron/main/index.ts:124-128` | `main-window.ts` 的 `close` 监听只保存窗口几何（第 80 行），没有 `preventDefault/hide/quit` → 主窗口被销毁；`window-all-closed` 直接 `app.quit()`（没有判断 tray/悬浮窗）。有悬浮窗存在时不触发该事件 → 应用继续运行、悬浮窗存活；没有悬浮窗时主窗口关闭即退出（与 `tray.enabled` 无关） |

`docs/ELECTRON.md` 的“设计补充”还写 `tray.enabled` 不在 UI 暴露，但 `TraySettings.vue` 实际已在设置页提供“启用系统托盘”开关（`settings-ui.test.ts` 有对应用例）——这是同一区块的另一处文档漂移。

现有自动化：`apps/desktop/e2e/specs/floating-v03.spec.ts:142`（E2E-V03-003）验证了“关闭主窗口后悬浮窗存活、可从悬浮窗重新打开主窗口”；没有覆盖“无悬浮窗、tray.enabled=true 时主窗口关闭是否应隐藏而非退出”的用例。`E2E-PROC-001` 只验证强杀后的 Java 清理。E2E-WIN-002 覆盖悬浮窗几何恢复。

**受影响功能**：V0.3 Copilot Mode 中用户关闭主窗口、只保留悬浮窗使用；托盘菜单/退出；`tray.enabled=false` 设置；点击穿透恢复路径；退出清理与“用户是否以为已退出”的认知；关闭语义文档/验收。

## 2. 建议决策（草案，待 Lead 批准）

**主窗口关闭 ≠ 隐式退出应用当仍有驻留入口。** 具体建议：

1. `tray.enabled=true` **或**存在悬浮窗（可见或隐藏）时，点击主窗口关闭按钮：`event.preventDefault()` 后隐藏主窗口（不销毁，保留会话/页面状态）；应用继续、托盘/悬浮窗保持可见（用户可感知，无“幽灵模式”）。
2. 没有托盘且没有悬浮窗时，关闭主窗口等同当前行为：最后一个窗口关闭 → `app.quit()` → 完整退出清理（`before-quit` 守卫/托盘/后端关闭不变）。
3. 显式“退出”（托盘「退出」/系统关机）：始终走 `app.quit()` → `before-quit` 完整清理，不受第 1 条影响。
4. `window-all-closed`：仅当 `tray.enabled=false` 且不存在任何仍可唤回的主窗口/悬浮窗时 `app.quit()`；不得在仅有隐藏窗口（用户可通过悬浮窗/托盘唤回）时悄悄退出或悄悄驻留。
5. 可发现性：主窗口被隐藏到托盘/悬浮窗后，托盘菜单与悬浮窗的「主窗口」入口必须可用；`tray.enabled=false` 且有悬浮窗时，悬浮窗「主窗口」按钮是唯一入口（须在 TASK-093 后可靠可点）。若 `tray.enabled=false` 且悬浮窗处于点击穿透，至少有全局“恢复交互”入口（TASK-093）。

> 备选方案：坚持 PRD 的“关闭主窗口 = 退出整机应用”。代价是必须修改已通过的 E2E-V03-003（主窗口关闭后悬浮窗存活）与 V0.3 双模式的桌面体验，且用户会因误关主窗口中断辅助；审查**不建议**选此方案，但最终由 Lead 决策。

## 3. 若批准，需要的配套改动（不在本轮实施）

- `electron/main/windows/main-window.ts`：`close` handler 按 `tray.enabled`/悬浮窗是否存在决定 hide 或放行（或把 tray/floating 状态以回调/参数传入，避免模块循环依赖）。
- `electron/main/index.ts`：`window-all-closed` 判断 tray 与隐藏窗口；确保 `before-quit` 仍仅一次、`app.exit(0)` 清理完整。
- `tray.enabled` 在设置页（`TraySettings.vue`）当前“需重启生效”；若关闭托盘后应用驻留，需要提示用户重启后关闭主窗口才会退出——或改为运行时生效（需评估）。
- 自动化：新增/更新 E2E（矩阵：`tray.enabled` true/false × 无悬浮窗/有悬浮窗（可见/隐藏）× 主窗口关闭/托盘退出）；更新 E2E-V03-003；确认强杀/退出残留测试仍通过。
- 文档：批准后以此 ADR 为准，对 PRD/ELECTRON/TASK-PLAN 的旧描述以“更正记录”方式追加说明（不修改冻结基线、不改写旧 ADR）；CHANGELOG 记录行为变更。

## 4. 状态

**草案，未批准。** 在 Lead 书面批准前，代码保持现行行为（主窗口 close 销毁；有悬浮窗时 `window-all-closed` 不会触发；无悬浮窗时退出），不得据本草案单方面修改实现。
