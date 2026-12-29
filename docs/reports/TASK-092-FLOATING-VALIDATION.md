# TASK-092 Electron 悬浮窗技术验证报告

> 日期：2026-12-29。任务状态：**DONE（自动化验证通过 + 用户本人 2026-12-29 确认完成 Windows 人工验收）**。
> 范围：只验证悬浮窗（创建/置顶/透明度/拖动/隐藏恢复/点击穿透/生命周期/退出清理）；不开发快捷键、系统音频采集、实时 AI 回答或完整双模式业务。
> 本期版本：代码版本仍为 0.1.0（V0.2 未发布；本任务未改版本号/打包）。

## 1. 执行前检查

| 项 | 结果 |
|---|---|
| Git | 分支 `main`，起点 `eac5f5c`（工作区干净）；开发结束后提交见交付说明 |
| 基线 | `docs/_design-baseline.md` 未改；V0.1 的 ADR 未改 |
| 文档 | 已读基线（§5 IPC/悬浮窗、§9 安全）、TASK-PLAN、PROJECT-STATUS、`ELECTRON.md`、`ADR-024/025/026`、V0.2 验收报告 |
| 架构 | `electron/main`（窗口/IPC/托盘/快捷键；`floating-window.ts` 已有独立 520×420 frameless BrowserWindow、alwaysOnTop、opacity、隐藏不销毁、几何持久化）；`electron/preload/index.ts` 仅 contextBridge 白名单；`renderer` Vue 3 + hash router `/floating`（FloatingLayout + FloatingView/FloatingToolbar/FloatingInput）；`FloatingSettings.vue` 已接入设置页的透明度/置顶预览；IPC 注册在 `ipc/window.ts` |
| V0.2 状态 | 代码/自动化审查整改完成；`eac5f5c` 已推送；0.2.0 未发布（真实 STT/D10 与真麦克风待验收） |

### 发现并报告的文档/实现冲突（未改基线/ADR）

1. **新 IPC 通道不在冻结基线 §5 表**：`_design-baseline.md` 的 IPC 表是 V0.1（17 个 invoke 通道）；本次按 `ARCHITECTURE.md` §7.3「新增 IPC 通道」流程（shared 类型 → main handler → preload 白名单 → 测试 → 同步 `ELECTRON.md`）增量登记，不改基线正文。既有先例：TASK-048 `windowSetNativeTheme`、TASK-052 `appOpenLogDir` 同为基线表外通道。**未改 ADR/基线**。
2. **主窗口关闭语义文档冲突**：`docs/TASK-PLAN.md:2151`（TASK-047）与 `PRD FR-002 设计补充` 写「主窗口关闭=退出整机应用」；`docs/ELECTRON.md:637/640` 写 `tray.enabled=true` 时 `preventDefault()+hide()` 不退出、`window-all-closed` 不自动退出。**实际代码**：`main-window.ts` 的 `close` 只做几何持久化，不 preventDefault → 主窗口被销毁；若悬浮窗仍存在（隐藏也算存在），`window-all-closed` 不触发 → 应用继续、悬浮窗存活（E2E-V03-003 实测）；没有悬浮窗时 `window-all-closed` → `app.quit()`。TASK-092 **未改**该行为，仅验证并记录；需 Lead 后续决定统一文档或行为（建议在 V0.3 起始 ADR 中明确主窗口关闭语义）。
3. `docs/ELECTRON.md` 二层校验表写「set-always-on-top / set-opacity 发起窗口必须是悬浮窗」，实际代码允许主窗口（设置页）调用（既有文档-实现偏差，未改）；本次新通道 `set-ignore-mouse-events` 明确允许主窗口设置页调用、仅作用于悬浮窗，并在 `ELECTRON.md` 登记。
4. `docs/ELECTRON.md:205` 原有「不设鼠标穿透」表述：V0.3 TASK-092 以**仅用户显式开启、默认关闭、可从主窗口设置关闭恢复、不持久化、不用于隐藏/规避**的点击穿透开关扩展；已把该行改为 V0.3 说明，并同步 IPC 表与校验表。

## 2. 技术实现说明（本次新增）

| 文件 | 变更 |
|---|---|
| `packages/shared/src/ipc.ts` | 新通道常量 `IPC.windowSetIgnoreMouseEvents = 'icp:window:set-ignore-mouse-events'`；加入 `INVOKE_CHANNELS`（17→18）；新增 `SetIgnoreMouseEventsPayload{ignore:boolean}`、`IgnoreMouseEventsResult`、`IcpApi.window.setIgnoreMouseEvents(payload)` |
| `apps/desktop/electron/preload/index.ts` | 白名单方法 `setIgnoreMouseEvents: (payload) => ipcRenderer.invoke(IPC.windowSetIgnoreMouseEvents, payload)`；不透传 ipcRenderer/Node |
| `apps/desktop/electron/main/windows/floating-window.ts` | 模块级 `ignoreMouseEvents`（默认 false，不持久化）；`setFloatingIgnoreMouseEvents(ignore): boolean`（未创建只记录、已创建调用 `window.setIgnoreMouseEvents(ignore)`；handler 的 `applied` 来自返回值）；`createFloatingWindow()` 与 `showFloatingWindow()` 时套用；`floatingWindowState()` 增加 `ignoreMouseEvents` |
| `apps/desktop/electron/main/ipc/window.ts` | `ipcMain.handle(IPC.windowSetIgnoreMouseEvents, …)`：只接受 `ignore: boolean`；否则 `{ok:false, code:'INVALID_ARGUMENT'}`（不抛异常）；成功 `{ok:true, ignore, applied, target:'floating'}`。不接受字符串/程序/路径/参数 → 不是任意系统命令执行入口 |
| `apps/desktop/src/components/settings/FloatingSettings.vue` | 新增「点击穿透（技术验证）」`el-switch`（`data-testid="floating-ignore-mouse-switch"`）；调用新 IPC；`applied:false` 时提示「悬浮窗尚未打开：点击穿透将在悬浮窗创建时生效」；`ok:false`/异常时 toast，不改变本地状态；不写设置/localStorage |
| `apps/desktop/test/floating-ignore-mouse.test.ts`（新） | 主进程状态 3 例：未创建时记录/创建时套用/恢复 false；单实例；hide→show 重新套用；销毁后重建 |
| `apps/desktop/test/floating-components.test.ts` | +1：FloatingToolbar 根 `icp-drag`、按钮 `icp-no-drag`；FloatingInput `icp-no-drag`；`tailwind.css` 的 `-webkit-app-region: drag/no-drag` |
| `apps/desktop/test/settings-ui.test.ts` | +2：点击穿透开关调用 `{ignore:true}` 再调用 `{ignore:false}`；`applied:false` 时显示“尚未打开”提示 |
| `apps/desktop/test/ipc-contract.test.ts` | 通道 17→18 断言；新通道在 `INVOKE_CHANNELS` 且 preload 已调用 |
| `apps/desktop/e2e/specs/floating-v03.spec.ts`（新） | 3 个 E2E：单实例/隐藏恢复/拖拽区；点击穿透 IPC 契约与参数校验；主窗口关闭后悬浮窗存活并可 `openMain` 重建主窗口 |

无新增第三方依赖；无 Java 后端改动；无新数据库迁移；无真实 AI/网络/麦克风访问。

## 3. 主窗口与悬浮窗生命周期

- **主窗口**：`createMainWindow()` 创建 1280×820 frameless 单实例窗口（`mainWindow` 模块变量）；`focusMainWindow()` 若不存在则 `createMainWindow()` 重建（E2E-V03-003 验证）；`window.icp.window.minimize/maximize/close` 作用于发起窗口。
- **悬浮窗（懒创建、单实例）**：首次 `window.icp.window.toggleFloating()`（或托盘「显示悬浮窗」/`toggle_floating` 全局快捷键）→ `showFloatingWindow()` → `createFloatingWindow()`；后续复用同一 `BrowserWindow`；默认 520×420（380×260–900×720）、`show:false` 创建后 `show()`、`frame:false`、`skipTaskbar:false`、title 「Interview Copilot — AI 辅助」（`page-title-updated` 拦截固定）、`alwaysOnTop` 默认 true（`floating` 层）、`opacity` 0.92（设置范围 0.6–1.0 clamp）、**关闭即隐藏**（`close` preventDefault + hide，不销毁）；几何变化写 `window-state.json.floating`，重启恢复（E2E-WIN-002）。
- **隐藏/恢复**：`toggleFloatingWindow()` 由 `nextToggleAction({exists, visible})` 决定 hide/show；每次 `showFloatingWindow()` 重新套用 `alwaysOnTop`/`opacity`/**`ignoreMouseEvents`**。`toggleFloating()` 返回切换后的真实可见性。
- **点击穿透**：`ignore=true` 只对悬浮窗调用 `setIgnoreMouseEvents(true)`；`ignore=false` 调用 `setIgnoreMouseEvents(false)` 恢复；状态在模块内存，应用退出/重启后默认关闭；窗口未创建时 `applied:false` 并记录，创建时自动套用（`UT-WIN-003`）。**恢复入口**：主窗口→设置→悬浮窗→「点击穿透（技术验证）」关闭（主窗口不在时可用托盘「显示主窗口」/再次启动应用唤出）。未设置 `setContentProtection`，无隐藏窗口/不可见运行行为。
- **主窗口关闭**：见冲突 2——实际行为为主窗口销毁，悬浮窗（若存在）存活；`openMain`/托盘可重建主窗口；不存在悬浮窗时 `window-all-closed` → `app.quit()`。
- **应用退出**：`before-quit` → 注销全局快捷键 → 销毁托盘 → `destroyFloatingWindow()`（移除 close 拦截后 `destroy()`）→ `backend.stop()`（`admin/shutdown` → 等待≤5s → `taskkill /PID /T /F`）→ `app.exit(0)`。E2E fixture `launched.close()` 等待进程退出并清理临时目录，当前无残留进程。另：AUD-06 的 `ICP_PARENT_PID` + 后端 `ParentProcessWatchdog` 处理强杀/崩溃时的 Java 退出。
- **共享状态说明**：`floatingWindowState()` 快照仅用于测试/诊断；`floatingWindowExists()` 判断 `floatingWindow && !isDestroyed`。

## 4. IPC 接口说明（TASK-092 新增）

| 项 | 内容 |
|---|---|
| 通道 | `icp:window:set-ignore-mouse-events`（invoke/handle） |
| 入参 | `{ ignore: boolean }`（`SetIgnoreMouseEventsPayload`） |
| 成功返回 | `{ ok: true, ignore: boolean, applied: boolean, target: 'floating' }`；`applied` 表示是否已作用到真实悬浮窗（未创建时 false，创建时套用） |
| 拒绝 | `{ ok: false, code: 'INVALID_ARGUMENT' }`（`ignore` 缺失/非 boolean）；不抛异常 |
| preload 白名单 | `window.icp.window.setIgnoreMouseEvents(payload): Promise<IgnoreMouseEventsResult>` |
| 主进程 | `electron/main/ipc/window.ts` handler → `floating-window.ts` 的 `setFloatingIgnoreMouseEvents` |
| 安全边界 | 仅控制悬浮窗点击穿透开关；不接收命令/路径/程序/参数；不暴露 `ipcRenderer`/Node/fs/child_process；主窗口不受影响；无新的事件通道；`INVOKE_CHANNELS` 18 项与 preload invoke 完全一致（`ipc-contract.test.ts`） |
| 相关既有通道（验证复用） | `icp:window:toggle-floating`、`icp:window:set-always-on-top`、`icp:window:set-opacity`、`icp:window:open-main`、`icp:window:close`、`icp:window:is-maximized` 等（均未改语义） |

`docs/ELECTRON.md` 的 IPC 契约表、补充说明、校验规则表已同步新增通道。冻结基线 `_design-baseline.md` 未改。

## 5. 自动化测试结果与命令

| 命令 | 结果 |
|---|---|
| `npm run typecheck` | 通过（exit 0） |
| `npm run lint` | exit 0（0 errors；既有 warnings） |
| `npm run verify`（`MAVEN_ARGS=-o` 离线） | **8/8 PASS**：lint / version / test:server / test:desktop / coverage / build:server / build / bundle |
| 后端测试 | **730 passed**（本任务未改后端；保持） |
| 前端测试 | **499 passed / 45 文件**（较 V0.2 收口 492 +7：新增 3 + settings-ui 2 + floating-components 1 + ipc-contract 1） |
| bundle | **1907 KB / 1910 KB**（通过；剩余 3 KB） |
| `npm exec --workspace @interview-copilot/desktop -- vitest run test/floating-ignore-mouse.test.ts` | 3 passed |
| `npm run test:e2e -w @interview-copilot/desktop -- e2e/specs/floating-v03.spec.ts` | **3 passed**（22.3s） |
| 全量 E2E（第一次） | 41 passed / 1 failed / 1 skipped — 失败 `history-settings.spec.ts:66`（HIST-001：打开历史会话后回答显示 `AI_STREAM_INTERRUPTED`，正文无「JVM 内存模型」）；该用例隔离重跑 **2 passed**（17.1s） |
| 全量 E2E（第二次） | **42 passed / 1 skipped（6.1m）**（含 TASK-092 的 3 例与既有 V0.2 全部 E2E；跳过项为需真实 Key 的可选 real-provider） |

说明：第一次全量 E2E 的 `HIST-001` 失败与 TASK-092 改动无关（本任务未改 chat/history/SSE 代码）；同一现象在此前 V0.2 审查期间也偶发过（隔离重跑通过）。记录为**既有偶发 flake，尚待根因定位**，本次未改断言绕过。点击穿透的系统级效果无法用 CDP/Playwright 合成鼠标事件证明（合成事件绕过 OS 命中测试），已列为 Windows 人工验收项。

## 6. 尚未完成的人工验收项目（Windows，必须人工执行后才可标 DONE）

见 §7 步骤。摘要：真实鼠标拖动、真实点击穿透与恢复、真实置顶（普通桌面/多显示器）、真实透明度视觉、托盘/任务栏观察、主窗口关闭后托盘与窗口行为人工确认。

## 7. Windows 人工验收步骤（待执行）

环境：Windows 11 x64，正常桌面（不要用全屏独占游戏；已知全屏游戏会让 `isAlwaysOnTop()` 返回 false）。记录日期、系统版本、显示器与结果。

| # | 步骤 | 期望 | 结果 |
|---|---|---|---|
| M-092-01 | 启动应用；通过 `toggle_floating` 快捷键（默认 Ctrl+Shift+Space）、托盘「显示悬浮窗」或主窗口设置 → 悬浮窗出现 | 独立窗口（约 520×420、frameless）、任务栏有项、标题/界面常显「Interview Copilot」「AI 辅助」，主窗口同时存在 | 待人工 |
| M-092-02 | 在悬浮窗顶栏空白处按住左键拖动 ≥100px；松开 | 窗口跟随鼠标移动；拖动后位置在 `window-state.json` 记录；按钮/输入框点击不被拖拽吞掉 | 待人工 |
| M-092-03 | 主窗口设置 → 悬浮窗 → 不透明度拖到 0.6 与 1.0；始终置顶开/关 | 悬浮窗实时变透明/恢复；开时在其他普通窗口之上、关时不置顶；主窗口外观不受影响 | 待人工 |
| M-092-04 | 用快捷键/调用 toggle 隐藏悬浮窗，再显示 | 隐藏不销毁（再次显示位置/内容仍在）；任务管理器/Alt+Tab 仍只有一个悬浮窗窗口 | 待人工 |
| M-092-05 | 主窗口设置 → 悬浮窗 → 打开「点击穿透（技术验证）」；在悬浮窗区域移动/点击/滚轮（下面放记事本/浏览器） | 鼠标点击/滚轮穿过悬浮窗落到下层窗口，悬浮窗不再接收点击；悬浮窗仍可见（无隐身/隐藏）；主窗口操作正常 | 待人工 |
| M-092-06 | 回主窗口设置关闭「点击穿透」；再到悬浮窗点击输入框/按钮 | 鼠标交互恢复（能聚焦、能点按钮）；开关默认/重启后为关闭 | 待人工 |
| M-092-07 | 让悬浮窗可见，关闭主窗口（标题栏 ✕）；观察 | 主窗口消失、应用未退出、悬浮窗仍在；点悬浮窗「主窗口」→ 主窗口重新出现；或托盘「显示主窗口」；再从托盘「退出」→ 所有窗口消失 | 待人工 |
| M-092-08 | 退出应用后检查任务管理器/任务栏/托盘 | 无 `electron.exe`/本应用 `java.exe` 残留；托盘图标消失；端口释放 | 待人工 |
| M-092-09 | （可选）`taskkill /F /IM electron.exe` 强杀后用任务管理器看 `java.exe` | 2–4 秒内 java 自行退出（`ICP_PARENT_PID` 守护）；无残留 | 待人工 |

> 自动化能验证的：窗口对象数量、可见性、URL、DOM 的 `-webkit-app-region` 计算样式、IPC 契约与状态调用、窗口隐藏/重建等（见 §5）。不能替代上面的人工项。

## 8. 风险与后续改进建议

1. **点击穿透恢复入口单一**：穿透后悬浮窗本身不可点，当前恢复只能靠主窗口设置；若主窗口已关闭，需要托盘「显示主窗口」或再次启动应用（单实例唤出）。正式 V0.3 建议：加可见的「点击穿透已开启」状态并评估用户可发现的快捷键/托盘菜单项（仅验证后可做；不自动持久化开启状态）。保持「用户可发现、可恢复」红线语义。
2. **主窗口关闭语义文档冲突未决**（见 §1 冲突 2）：关闭主窗口 = 销毁主窗口，但有悬浮窗时应用不退出；如果直接遵循 PRD/TASK-PLAN 的“关闭主窗口=退出整机应用”则当前行为不符，若遵循 ELECTRON.md 的“关闭隐藏到托盘”则当前代码不符且会令用户误以为已退出。V0.3 开工前应由 Lead 用 ADR 统一并补 E2E。
3. **Bundle 余量仅 3 KB（1907/1910）**：TASK-092 已新增约 1.8 KB。任何后续渲染层代码都需先做体积优化或由负责人重新评估预算；不建议继续在 V0.3 桌面体验功能上直接叠加组件而不做预算规划。
4. **文档与实现偏差**：ELECTRON.md 中 set-always-on-top/set-opacity“发起窗口必须是悬浮窗”与代码不符（设置页在主窗口调用），建议下一轮文档修正或加 sender 校验（本次未动）。
5. **双顶栏观察（既有）**：`FloatingLayout.vue` 自带一条 header（brand/badge，`icp-drag`）+ `FloatingView` 内 `FloatingToolbar` 又有一条（brand/badge/主窗口按钮，`icp-drag`）→ 悬浮窗可能出现两条顶栏（V0.1 遗留）。TASK-092 未改（范围外），建议在 V0.3 桌面体验任务中统一为一个标题栏。
6. **E2E 既有偶发**：`history-settings.spec.ts:HIST-001` 曾出现 `AI_STREAM_INTERRUPTED`；隔离重跑和第二次全量通过。建议保留 trace 继续定位根因（非本次改动引入）。
7. **全屏游戏环境**：独占全屏进程占前台时 `isAlwaysOnTop()` 返回 false（纯 Electron 探针复现）；自动化验收/人工验收应在正常桌面进行并记录环境。
8. **拖动/穿透的系统级行为**只能人工验收，自动化仅覆盖 DRAG CSS 与 IPC 状态调用，不应把自动化通过当成真实桌面行为已通过。

## 9. 代码变更范围（文件列表）

- `packages/shared/src/ipc.ts`
- `apps/desktop/electron/preload/index.ts`
- `apps/desktop/electron/main/windows/floating-window.ts`
- `apps/desktop/electron/main/ipc/window.ts`
- `apps/desktop/src/components/settings/FloatingSettings.vue`
- `apps/desktop/test/floating-ignore-mouse.test.ts`（新增）
- `apps/desktop/test/floating-components.test.ts`
- `apps/desktop/test/settings-ui.test.ts`
- `apps/desktop/test/ipc-contract.test.ts`
- `apps/desktop/e2e/specs/floating-v03.spec.ts`（新增）
- `docs/TASK-PLAN.md`（附录 C / TASK-092 任务卡与状态）
- `docs/PROJECT-STATUS.md`（V0.3 章节）
- `docs/ELECTRON.md`（新 IPC 通道、说明与校验规则）
- `docs/reports/TASK-092-FLOATING-VALIDATION.md`（本文件，新增）
- `CHANGELOG.md`（Unreleased 的 TASK-092 技术验证条目）

## 10. Windows 本机验收辅助执行记录（2026-12-29）

> 环境：Windows（1920×1080、100% 缩放）；用当前构建（`627057a` 的 out/main + build/server）。

**方法与限制（如实说明）**：本会话的 Computer Use 报告 `systemInput: false`（不能发送真实系统级鼠标/键盘输入）；计划先用记事本切前台，但 CUA 申请“记事本”访问时审批超时，未重试、未使用记事本。替代做法：用 Playwright 驱动应用 UI/IPC，加上一个**临时自建的 Windows Forms 顶层窗口**（位于 420,180 500×300）作为“其他应用窗口”切换前台；用只读 Win32 API（`GetWindowLongPtr` 的 `WS_EX_TOPMOST`/`WS_EX_TRANSPARENT`/`WS_EX_LAYERED`、`GetLayeredWindowAttributes`、`EnumWindows` 的 Z 序、`WindowFromPoint`）观察系统状态。脚本位于 `C:\icp-env\tmp\task092-manual-acceptance.cjs`、`win-inspect.ps1`、`task092-foreground-window.ps1`；结果 `C:\icp-env\tmp\task092-manual-result.json`（**20 PASS / 1 NOT_VERIFIED**）；截图 `task092-manual-shots\01-main.png`…`07-main-closed-floating.png`。
> **不能替代物理鼠标的动作**：真实鼠标按住拖动窗口（Chromium 的 `-webkit-app-region: drag` 需要 OS 级输入）与真实点击/滚轮穿透；这两项仍标“待人工”。未使用 `SendInput`/脚本伪造系统输入。

| 清单项 | 本轮结果 | 证据 |
|---|---|---|
| ① 悬浮窗创建与拖动 | **创建：PASS；拖动：NOT_VERIFIED；按钮/输入框不误触拖动：PASS** | `toggleFloating` → 窗口 `#/floating`，Win32 `Interview Copilot — AI 辅助` rect `1368,588–1904,1016`（Electron bounds 1376,588 520×420），`WS_EX_TOPMOST=true`。Playwright/CDP 在拖拽区（200,14）合成鼠标按下+移到（330,104）后 bounds **未变**（1376,588 520×420）→ CDP 合成事件无法替代真实拖动，保留人工项。输入框点击并填入「拖动/点击测试：输入框可用」成功且 bounds 不变；拖拽区按钮「主窗口」点击正常触发 `openMain`；E2E 已断言计算样式：toolbar=drag、button/input=no-drag |
| ② 窗口置顶 | **PASS（其他顶层窗口切换前台后）** | 自建 WinForms 窗口（pid 39172，hwnd 591620）显示并成为前台（`GetForegroundWindow`）；Win32 Z 序：该前台窗口 z=21，悬浮窗 z=4 且 `WS_EX_TOPMOST=true`，主窗口 z=27 非 topmost → 悬浮窗压在前台普通窗口之上。未用记事本（见上） |
| ③ 透明度 | **PASS** | 设置页 UI 聚焦滑块并按 8 次 ←：Electron `getOpacity()=0.76`，Win32 `GetLayeredWindowAttributes` alpha=193（≈0.76×255）；恢复后 opacity=0.92。截图 03/04 |
| ④ 点击穿透 | **OS 命中测试 PASS；真实物理点击/滚动待人工** | 设置页「点击穿透（技术验证）」开关 → 悬浮窗 `WS_EX_TRANSPARENT=true`（layered、alpha 234）；同一屏幕点（1636,802）的 `WindowFromPoint` 由悬浮窗 hwnd 1902352 变为 Program Manager（桌面窗口，非悬浮窗）→ 系统命中测试已穿过悬浮窗。未发送真实物理点击与滚轮（systemInput=false）→ 按清单人工复核 |
| ⑤ 点击穿透恢复 | **PASS** | 再次点设置开关 → `WS_EX_TRANSPARENT=false`；同一坐标 `WindowFromPoint` 回到悬浮窗 hwnd；截图 05 对应开启态设置 |
| ⑥ 重启行为 | **PASS** | 开启穿透后 `app.close()` 正常退出（electron main 存活检查为 false）；用同一数据目录重启 → 新建悬浮窗 `WS_EX_TRANSPARENT=false`，`WindowFromPoint` 命中悬浮窗外层 hwnd；说明未持久化、重启恢复默认关闭 |
| ⑦ 主窗口关闭 | **PASS（主窗口标题栏 ✕ → 悬浮窗存活 → 从悬浮窗重新打开主窗口）** | 点主窗口标题栏关闭按钮后：Electron main 仍存活、窗口列表仅剩 `#/floating`（visible）；点悬浮窗「主窗口」→ 主窗口 URL 回到 `#/` 且两窗口同时存在。托盘「显示主窗口」走同一个 `focusMainWindow()`（未实际点托盘菜单，系统输入不可用） |
| ⑧ 应用退出清理 | **PASS（调用与托盘退出相同的 `app.quit()` 处理路径）** | 退出前本应用 electron PIDs：33988,39296,48912,52040,55128；退出后为空；java pid 39388 已不存在；后端端口不再监听。**未实际点托盘图标**（systemInput=false）；托盘「退出」菜单项的实现是 `app.quit()`，本次调用同一入口 |

**其他记录**：测试用临时 provider「TASK-092 验收测试供应商」在退出前通过 `DELETE /providers/{id}` 清理（PASS），临时数据目录已删除；测试结束后前台已回到 DSH 窗口，无本应用残留进程。**本机验收中观测到既有 UI 问题**：悬浮窗截图同时出现两条顶栏（`FloatingLayout` 自带 header + `FloatingView` 内 `FloatingToolbar`，详见 §8 风险 5）。**结论**：TASK-092 仍**不标 DONE**——真实鼠标拖动、真实点击/滚轮穿透两项人工验收未完成；其余 7 项有自动化/Win32 证据（其中①的创建与按钮/输入交互、④的 OS 命中测试已通过）。`task092-manual-result.json` 内 `drag-mouse-cdp` 为 NOT_VERIFIED。
## 11. 用户 Windows 人工验收归档（2026-12-29，关闭 TASK-092）

- **验收人**：用户本人（人工验收由用户执行，非本会话自动执行）。
- **确认依据**：用户 2026-12-29 在任务消息中明确确认「Windows 人工验收已由用户完成」，并要求将实际验收结果归档、正式关闭 TASK-092。原话要点：「Windows 人工验收已由用户完成。」
- **验收范围**：§7 的 M-092-01～M-092-09 人工项目，包括 §10 中本会话无法替代的实际鼠标拖动（悬浮窗顶栏空白处拖动、按钮/输入框不误触）、真实物理鼠标点击/滚轮穿透与恢复、真实置顶/透明度/重启/主窗口关闭/应用退出清理等。§10 的自动化 + Win32 只读探针结果（20 PASS / 1 NOT_VERIFIED）继续作为辅助记录保留。
- **用户提供的具体结果**：仅“人工验收已完成”的确认；**未提供逐项通过/失败清单、异常描述、Windows 版本/缩放/显示器、截图或日志**。本报告不把这些细节写成实测结论。
- **结论**：以用户本人确认作为 Windows 人工验收通过的依据；自动化验证（§5、§10）与用户人工验收确认合并满足 TASK-092 验收条件 → **TASK-092 = DONE（2026-12-29）**。§10 末尾“仍不标 DONE”的当时结论即日起被本节取代。
- **待用户补充（不阻塞本次按确认关闭；用于完整验收证据链）**：
  1. 验收日期/时间与 Windows 版本、架构、显示器缩放；
  2. §7 逐项结果（通过/失败/未做）与异常记录；
  3. 真实鼠标拖动与点击/滚轮穿透的观察结果或截图；
  4. 是否使用记事本/浏览器、是否实际通过托盘菜单“退出”、退出后任务管理器观察结果；
  5. 可选：`taskkill /F` 后 java 自动退出（M-092-09）的观察结果。
- **自动化证据重述**：提交 `627057a`（代码）/`309225e`（本机辅助验收记录）后：`verify` 8/8（后端 730 passed、前端 499 passed / 45 文件、typecheck 通过、bundle 1907 KB / 1910 KB）；E2E `floating-v03.spec.ts` 3 passed；全量 E2E 第二次运行 42 passed / 1 skipped（第一次 41 passed / 1 failed / 1 skipped，失败为既有 HIST-001 偶发；根因见 `docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md` §5，本次未改产品代码）。本文件 §10 与 `.txt` 辅助记录均来自真实执行。