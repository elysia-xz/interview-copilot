# 测试执行报告 — Interview Copilot 0.1.0

> 报告文件：`docs/reports/TEST-REPORT-0.1.0.md`
> 生成日期：2026-12-03
> 对应任务：TASK-059（测试收口）
> 执行人：开发负责人（AI Agent）
> 执行环境：Windows 11 (10.0.26300)，Node 24.18.0，JDK 21.0.12，Electron 45.5.0

---

## 1. 结论摘要

| 维度 | 结果 | 判定 |
|---|---|---|
| 后端单元/集成测试 | **459 通过 / 0 失败 / 0 跳过** | ✅ |
| 前端单元/组件测试 | **448 通过 / 0 失败**（36 个测试文件） | ✅ |
| E2E（Playwright + 真实 Electron） | **31 通过 / 0 失败 / 1 跳过**（跳过项=真实供应商联调，需显式密钥） | ✅ |
| 质量门禁 `npm run verify` | **8/8 PASS**（lint / version / server / desktop / coverage / build:server / build / bundle） | ✅ |
| 后端覆盖率（JaCoCo） | 行 **86.42%**、分支 **70.08%**（门槛 70/60） | ✅ |
| 前端覆盖率（v8） | 行 **82.68%**、分支 **73.63%**、函数 **71.1%**、语句 **81.76%**（门槛 70/60/60/60） | ✅ |
| E2E 稳定性 | 连续 3 轮全绿（详见 §6） | ✅ |
| P0/P1 未关闭缺陷 | **0** | ✅ |
| 已登记 P2/P3 风险 | 52 条（见 §7 与各批次记录） | 已登记 |

**总体判定：V0.1 测试收口通过，具备进入发布准备的条件。**

---

## 2. 测试分层与数量

| 层级 | 工具 | 数量 | 说明 |
|---|---|---|---|
| 后端单元测试 | JUnit 5.12.2 + Mockito 5.17.0 | 459 | 含适配器契约、SSE 归一化、策略（超时/重试）、凭据、设置、会话状态机、数据库迁移等 |
| 后端集成测试 | Spring Boot Test + JDK HttpServer 桩 | 包含在 459 内（`@Tag("integration")` 49 例） | 真实启动 Spring 上下文，上游用本地 `HttpServer` 桩 |
| 前端单元/组件测试 | Vitest 5.1.2 + jsdom + @vue/test-utils | 448 | 服务层、store、composable、组件行为、E2E 辅助脚本自检 |
| 端到端测试 | Playwright 1.65.1 + Electron | 31（+1 跳过） | 真实启动 Electron + 真实 Java 后端；AI 上游用本地桩 |
| 冒烟测试 | `scripts/smoke.ps1` | 16 项检查 | 含安装布局校验（`-Installed`） |

---

## 3. 覆盖率详情

### 3.1 后端（JaCoCo 0.8.16）

| 指标 | 覆盖 | 总量 | 比例 | 门槛 | 判定 |
|---|---|---|---|---|---|
| 行 | 3092 | 3578 | **86.42%** | ≥70% | ✅ |
| 分支 | 1157 | 1651 | **70.08%** | ≥60% | ✅ |

命令：`apps\server\mvnw.cmd -f apps/server/pom.xml -B test jacoco:report`
门禁：`mvnw verify` 阶段 `jacoco:check`（行 ≥0.70、分支 ≥0.60）

### 3.2 前端（Vitest v8）

| 指标 | 比例 | 门槛 | 判定 |
|---|---|---|---|
| 行 | **82.68%** | ≥70% | ✅ |
| 分支 | **73.63%** | ≥60% | ✅ |
| 函数 | **71.1%** | ≥60% | ✅ |
| 语句 | **81.76%** | ≥60% | ✅ |

高覆盖模块（≥95%）：`useAutoScroll`、`session-title`、`clipboard`、`debounce`、`sse-parser`、`provider` store、`theme`。

### 3.3 与 TASK-040 基线对比

| 指标 | TASK-040（批次 37） | 本次（0.1.0 收口） | 变化 |
|---|---|---|---|
| 前端行 | 77.78% | **82.68%** | **+4.90 pt** |
| 前端分支 | 68.11% | **73.63%** | **+5.52 pt** |
| 后端行 | 86.61% | 86.42% | −0.19 pt（新增少量未覆盖分支） |
| 后端分支 | 70.44% | 70.08% | −0.36 pt（同上） |

后端微降原因：TASK-047～052 新增的托盘/启动画面/主题/错误分支中有少量平台相关分支无法在单测覆盖（需真实窗口）。**仍显著高于门槛**，不构成回退风险；已登记 R-154。

---

## 4. 执行命令与结果

```powershell
# 1) 全量门禁（不含 E2E）
npm run verify
# → lint PASS / version PASS / test:server PASS / test:desktop PASS
#   coverage PASS / build:server PASS / build PASS / bundle PASS   8/8

# 2) 全量门禁 + E2E
npm run verify -- -IncludeE2E
# → 9 步全 PASS

# 3) 单独执行
npm run test:server      # 459 passed
npm run test:desktop     # 448 passed（36 files）
npm run test:e2e:run     # 31 passed + 1 skipped（约 4 分钟）

# 4) 冒烟（含安装布局）
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/smoke.ps1 -Installed
# → 16 PASS / 0 FAIL
```

---

## 5. E2E 用例清单（31 通过 + 1 跳过）

| 文件 | 用例 | 覆盖 |
|---|---|---|
| `app.spec.ts` | E2E-APP-001/002 | 启动、主窗口、后端 READY、仅本地 `file://` |
| `app.spec.ts` | E2E-CHAT-001/002 | 流式回答、停止中断 |
| `history-settings.spec.ts` | E2E-HIST-001、E2E-SET-001 | 历史会话可见可打开；设置保存后重载保持 |
| `floating.spec.ts` | E2E-WIN-001/002 | 悬浮窗显隐、关闭仅隐藏、几何重启恢复 |
| `floating-ipc.spec.ts` | E2E-FLOAT-003/004 | 透明度 clamp、置顶作用域、未创建防御、重启恢复 |
| `shortcut.spec.ts` | E2E-SHORT-001/002 | 快捷键注册与列表一致、非法改键被拒 |
| `tray.spec.ts` | E2E-TRAY-001/002 | 托盘存在与菜单文案、`tray.enabled=false` 不创建 |
| `theme.spec.ts` | E2E-THEME-001/002/003 | 深色立即生效+不重载+重启保持、浅色无 dark class、system 即时跟随 |
| `providers.spec.ts` | E2E-PROV-001/002 | 新增→测试→同步；删除确认与取消 |
| `settings-about.spec.ts` | E2E-SET2-001/002/003 | 透明度实时生效+重启保持、关于页版本目录红线、打开数据目录 |
| `window-chrome.spec.ts` | E2E-CHROME-001～004 | 标题栏常显、最大化事件同步、全 `file://` 无外部请求、图标可加载 |
| `ui-states.spec.ts` | E2E-UI-002/003/004 | 问答引导跳转、无历史空态、离线横幅出现→重试→恢复 |
| `regression-sprint3.spec.ts` | E2E-REG-001 | Sprint 3 五能力串联矩阵（11 项断言） |
| `regression-cross.spec.ts` | E2E-REG-002 | 启动→问答→历史→悬浮窗→退出→重启数据仍在 |
| `real-provider.spec.ts` | E2E-REAL-001（**跳过**） | 真实供应商联调，需 `ICP_REAL_*` 环境变量 |

> **真实供应商验证**：已于 2026-12-03 用真实账号手动执行通过（探测 582–787 ms、同步 2 模型、真实流式回答 1738 字符），记录见 `TEST-REPORT-V0.1.md` 批次 50。该用例默认跳过，CI 不依赖外网。

---

## 6. E2E 稳定性（3 轮）

| 轮次 | 结果 | 耗时 |
|---|---|---|
| 第 1 轮 | 31 passed / 0 failed / 1 skipped | ≈4 min |
| 第 2 轮 | 31 passed / 0 failed / 1 skipped | ≈4 min |
| 第 3 轮 | 31 passed / 0 failed / 1 skipped | ≈4 min |

**flaky 数量：0**。历史 flaky 已修复并在报告中留痕：

| 编号 | 现象 | 修复 |
|---|---|---|
| D-90 | 全量跑 `E2E-SHORT-002` 偶发失败（`registered` 竞态） | 改为只断言 `action=accelerator`，不比较瞬时注册态 |
| D-94 | `E2E-SHORT-001` 两次观测跨越异步注册窗口 | `expect.poll` 等待一致 |
| D-106 | 满载时 `E2E-THEME-001` 主题丢失 | 设置加载重试上限 5 s → **30 s** |

---

## 7. 缺陷与已知问题

### 7.1 P0/P1 缺陷（必须修复）— 全部已关闭

| 编号 | 级别 | 问题 | 状态 |
|---|---|---|---|
| D-79 | P0 | `http.ts` 期望 `baseUrl` 而 preload 返回 `apiBase` → 真实应用所有 API 失败 | 已修复（+回归单测） |
| D-89 | P0 | 重复注册 IPC 通道导致 `whenReady` 链中断、主窗口不出现 | 已修复 |
| D-101 | P1 | `set-opacity`/`set-always-on-top` 载荷字段不一致 → 静默无效 | 已修复 |
| D-115 | P0 | `splash.html` 未进入产物 → **打包版启动即退出** | 已修复 |
| D-116 | P1 | asar 打入 `node_modules`（77.78 MB / 2309 个 `.map`） | 已修复（1.81 MB / 0 个） |
| D-80 | P1 | 历史会话消息未桥接到问答页 → 打开历史为空 | 已修复 |
| D-92 | P1 | 主题初始化只尝试一次 → 重启丢主题 | 已修复 |
| D-114 | P1 | E2E 运行真实弹出资源管理器 | 已修复 |

### 7.2 P2/P3 已知问题（不影响发布，登记处理）

| 编号 | 级别 | 问题 | 影响 | 规避 / 计划 |
|---|---|---|---|---|
| R-124 | P2 | 凭据降级状态在界面不可见 | 用户无法得知当前用 CredMan 还是 DPAPI | 后端无端点，V0.1 不新增接口；列入后续版本 |
| R-129 | P2 | 日志目录无"一键打开"入口 | 需手动进数据目录 | 需新增 IPC 通道并登记 ADR |
| R-143 | P2 | 六个页面的三态未完全收敛到同一组件 | 视觉一致、实现分散 | 后续统一 |
| R-148 | P3 | 两次构建 SHA256 不同（时间戳） | 无法做字节级校验 | 说明即可，非缺陷 |
| R-150 | P3 | 构建失败提示分支未逐项实测 | 异常提示可能不够精准 | TASK-063 手工验收 |
| R-151 | **P2** | **Windows 10 未实测** | 仅 Win11 验证 | 最终报告明确披露 |
| R-152 | P2 | SmartScreen 实际拦截行为未实测 | 用户可能遇到提示 | DEPLOYMENT 附录 A 说明 + 哈希校验 |
| R-154 | P3 | 后端覆盖率较 TASK-040 下降 0.19/0.36 pt | 无 | 已说明原因（平台相关分支） |

> 完整风险清单（52 条 R-xxx）见 `docs/reports/TEST-REPORT-V0.1.md` 各批次，TASK-064 会汇总为最终"已知问题清单"。

---

## 8. 未验证场景（明确披露）

| 场景 | 原因 | 影响 |
|---|---|---|
| Windows 10 21H2 | 本机仅 Windows 11 | 兼容性声明受限，已在发布说明标注 |
| SmartScreen 拦截弹窗 | 本机未触发 | 用户实际体验可能不同 |
| 真实 Anthropic / Gemini 供应商 | 无可用账号 | 仅 OPENAI_COMPATIBLE 做过真实验证，另两种为桩验证 |
| 真人键鼠/OBS 类场景 | 无法自动化 | 快捷键需人工按键验证 |
| 长时运行内存曲线 | 未做浸泡测试 | 长时间使用稳定性未量化 |
| 跨版本回滚 | 无历史安装包 | 仅验证同版本覆盖与卸载重装 |

---

## 9. 测试资产位置

| 资产 | 路径 | 是否入库 |
|---|---|---|
| 后端测试 | `apps/server/src/test/java/**` | ✅ |
| 前端测试 | `apps/desktop/test/**` | ✅ |
| E2E 用例 | `apps/desktop/e2e/specs/**` + `e2e/fixtures/**` | ✅ |
| 前端覆盖率报告 | `apps/desktop/coverage/` | ❌（gitignore） |
| 后端覆盖率报告 | `apps/server/target/site/jacoco/` | ❌（gitignore） |
| E2E 失败产物 | `apps/desktop/test-results/` | ❌（gitignore） |
| 批次执行记录 | `docs/reports/TEST-REPORT-V0.1.md`（批次 1–55） | ✅ |
