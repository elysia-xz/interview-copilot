# 贡献指南（CONTRIBUTING）

本文件是 Interview Copilot 的协作契约。所有代码、文档、配置变更必须遵循本文件；与 `docs/_design-baseline.md` 冲突时以基线为准。

---

## 1. 分支模型

| 分支 | 用途 | 命名规则 | 示例 |
|---|---|---|---|
| `main` | 受保护分支，始终可构建 | — | — |
| 功能分支 | 开发单个任务 | `feat/TASK-<编号>-<slug>` | `feat/TASK-009-electron-skeleton` |
| 修复分支 | 修复缺陷 | `fix/TASK-<编号>-<slug>` | `fix/TASK-027-sse-cancel` |
| 杂务分支 | 工程/配置/文档 | `chore/TASK-<编号>-<slug>` | `chore/TASK-003-npm-workspaces` |

**规则**：

1. `main` **不直接推送**，只能通过 PR 合并。
2. 一个分支只做**一个任务**；跨任务需拆分支。
3. 分支名 slug 使用小写字母、数字与连字符，不超过 40 字符。
4. 合并方式：**Squash merge**（保持 `main` 线性历史），合并后删除源分支。
5. 责任人：任务卡持有者负责实现与自测；技术负责人（Lead）负责 Code Review 与合并。

```powershell
git switch -c feat/TASK-009-electron-skeleton main
# ... 开发与提交 ...
git push -u origin feat/TASK-009-electron-skeleton
```

---

## 2. 提交信息规范

采用 **Conventional Commits**，且 **footer 必须包含 `Refs: TASK-0xx`**。

```text
<type>(<scope>): <subject>

<body 可选，说明动机与做法>

Refs: TASK-009
```

**合法 type**：`feat`、`fix`、`refactor`、`test`、`docs`、`chore`、`build`、`ci`
**scope**：模块名或目录名，如 `repo`、`desktop`、`server`、`db`、`ai`、`sse`、`docs`、`deps`
**subject**：祈使句、小写开头、不加句号、≤72 字符

合法示例：

```text
chore(repo): initialize monorepo skeleton

Refs: TASK-001
```

```text
feat(server): add /health endpoint with db probe

Refs: TASK-005
```

非法示例（将被校验拒绝）：

| 示例 | 原因 |
|---|---|
| `Update readme` | 无 type/scope，且首字母大写 |
| `feat: add health` | 缺 scope |
| `feat(server): add health` | 缺 `Refs:` footer |
| `Feat(server): Add health.` | type 大写、subject 大写且带句号 |

**破坏性变更**：在 footer 增加 `BREAKING CHANGE: <说明>`。

提交信息校验正则（供脚本复用）：

```regex
^(feat|fix|refactor|test|docs|chore|build|ci)\([a-z0-9-]+\): [a-z].{0,71}$(?s).*^Refs: TASK-\d{3}$
```

---

## 3. PR 流程

1. 从 `main` 切分支 → 实现 → 本地跑通 `npm run lint`、`npm run typecheck`、相关测试。
2. 推送分支并用 PR 模板提 PR（模板：`.github/pull_request_template.md`）。
3. 至少 1 名 Reviewer 通过；P0/P1 问题必须清零。
4. Squash merge 到 `main`，删除源分支。
5. 合并前确认 **工作区无敏感文件**：无 `.env` 真实值、无 `*.db`、无日志、无构建产物。

### PR 审查清单（同时是模板勾选项）

**功能**
- [ ] 实现与任务卡验收标准逐条对应
- [ ] 未超出任务范围（无未授权功能）
- [ ] 异常路径有处理（失败、超时、取消、空态）

**基线一致性**
- [ ] 端口/路径/环境变量/表名/错误码/SSE 事件/IPC 通道与基线一致
- [ ] 版本与基线 §2 一致，未擅自升降级
- [ ] 数据库变更通过 Flyway（新增 `Vn__`，不改历史脚本）

**安全**
- [ ] 无 API Key 明文进入前端/DB/日志
- [ ] 无 `setContentProtection`、无窗口隐藏/进程注入/键鼠模拟/OCR 窃题
- [ ] 渲染进程未直接持有密钥，IPC 参数已校验
- [ ] AI 输出经 DOMPurify 清洗后再渲染

**测试**
- [ ] 新增/修改逻辑有对应测试，且实际执行通过（附命令与输出摘要）
- [ ] 未伪造测试结果；未执行的测试标注 NOT RUN 并说明原因

**风格与文档**
- [ ] 通过 `npm run lint`、Prettier 格式化
- [ ] 提交信息符合规范且含 `Refs: TASK-0xx`
- [ ] 受影响文档已更新（TASK-PLAN 状态、PROJECT-STATUS、README/DEVELOPMENT）

---

## 4. 本地质量门禁

```powershell
npm.cmd run lint        # ESLint（TS/Vue）
npm.cmd run typecheck   # vue-tsc 类型检查
npm.cmd run test:server # 后端测试（Maven）
npm.cmd run test:desktop# 前端单测（Vitest）
npm.cmd run verify      # 聚合校验（随任务逐步落地）
```

**DoD（完成定义）**：代码 + 测试通过 + 文档更新 + Code Review 通过，四者缺一不可。

---

## 5. 红线（合入阻断项）

出现以下任一情况，PR 直接拒绝，不进入技术讨论：

- 隐藏 AI 使用、伪装人类作答、欺骗考官；
- 规避监考/考试检测、对抗录屏或屏幕共享；
- 后台截屏、OCR 窃题、进程注入、模拟键鼠代答；
- API Key 明文落库/落日志/进渲染进程；
- 未授权的新技术栈或依赖（见 `docs/_design-baseline.md` §14 ADR）。

---

## 6. 文档约定

- `docs/_design-baseline.md` 为**唯一事实来源**；文档间冲突以基线为准。
- 每完成一个任务：更新 `docs/TASK-PLAN.md` 对应任务状态与 `docs/PROJECT-STATUS.md`。
- 文档索引维护在 `docs/README.md`。
