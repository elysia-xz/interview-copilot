# Interview Copilot 任务计划（TASK-PLAN）

> **文档版本**：v0.1（评审稿）
> **文档日期**：2026-11-30
> **文档状态**：评审中（**全部任务状态为 TODO，尚未开工**）
> **适用产品版本**：0.1.0（V0.1）
> **唯一事实来源**：[`_design-baseline.md`](./_design-baseline.md) v0.1.0（冻结候选，2026-11-30）
> **文档责任**：技术负责人（Lead）维护；产品负责人评审范围一致性
> **任务总量**：TASK-001–TASK-064，共 64 条，划分 Sprint 0–4
> **当前仓库状态**：`C:\Users\Lenovo\Desktop\ms` 仅有 `docs/` 下正在并行撰写的文档，**无 Git 仓库、无任何代码、无构建产物**；`git init` 在 TASK-001 执行。本文所有"验收标准"均为**待验证条件**，不代表已完成开发或测试。

本文把基线 §12 的任务编号与 Sprint 划分（Sprint 0 = TASK-001..014，Sprint 1 = 015..028，Sprint 2 = 029..042，Sprint 3 = 043..056，Sprint 4 = 057..064）展开为可执行的任务卡，逐条给出固定 9 字段、依赖、修改文件、可勾选验收标准与测试用例编号。文中出现的端口（18765 + 18766–18774 回退）、API 前缀（`/api/v1`）、令牌头（`X-ICP-Token`）、环境变量（`ICP_*`）、表名/列名、IPC 通道、错误码、版本矩阵、文件路径，全部以基线为准，逐字一致；基线未覆盖而本文确需补充的执行细节（如任务之间的交接方式、测试编号规则），以 `> 设计补充：…` 标注，不构成对基线的偏离。

## 关联文档

| 文档 | 路径 | 与本文的关系 |
|---|---|---|
| 设计基线（唯一事实来源） | [`_design-baseline.md`](./_design-baseline.md) | 任务 ID、Sprint 范围、依赖、技术栈、验收冒烟清单的唯一依据；冲突时以基线为准 |
| 产品需求文档 | [`PRD.md`](./PRD.md) | FR-001–FR-018 与本文 §2 映射表对应；验收标准的产品口径来源 |
| 架构设计 | [`ARCHITECTURE.md`](./ARCHITECTURE.md) | 模块边界与构建流水线；支撑 TASK-006/007/019/027 的技术实现 |
| 数据库设计 | [`DATABASE.md`](./DATABASE.md) | V1/V2 迁移 SQL 原文；TASK-007 必须逐字使用 |
| ER 图 | [`ER-DIAGRAM.md`](./ER-DIAGRAM.md) | 实体关系；TASK-007/017/018/026 的数据模型依据 |
| API 文档 | [`API.md`](./API.md) | 端点、请求/响应、SSE 协议、错误码；TASK-006/017/018/023/025/026/027 的契约来源 |
| AI 集成 | [`AI-INTEGRATION.md`](./AI-INTEGRATION.md) | 适配器接口、三协议解析、重试/超时/取消、提示词模板全文；TASK-019–024/028 依据 |
| Electron 桌面端 | [`ELECTRON.md`](./ELECTRON.md) | 进程模型、IPC 契约、窗口/快捷键/托盘、CSP、打包；TASK-009/011/012/043–052 依据 |
| 安全设计 | [`SECURITY.md`](./SECURITY.md) | 密钥生命周期、CredMan/DPAPI、令牌、CSP、日志脱敏、红线落地；TASK-008/015/016/054 依据 |
| 开发指南 | [`DEVELOPMENT.md`](./DEVELOPMENT.md) | 环境、命令、目录、分支/提交、调试、Checklist；TASK-002/003/004/013 依据 |
| 测试计划 | [`TEST-PLAN.md`](./TEST-PLAN.md) | 测试策略、用例表、覆盖率门槛；与本文测试用例编号规则（§4）对接 |
| 部署交付 | [`DEPLOYMENT.md`](./DEPLOYMENT.md) | 构建流水线、安装包结构、签名策略、卸载/回滚；TASK-012/057/058/064 依据 |
| 变更记录 | [`CHANGELOG.md`](../CHANGELOG.md) | V0.1 版本变更（TASK-061 交付） |

## 版本记录

| 版本 | 日期 | 状态 | 变更摘要 | 作者 |
|---|---|---|---|---|
| v0.1 | 2026-11-30 | 评审稿 | 首次成稿：任务管理规范、18 项 V0.1 能力映射、里程碑与依赖图、关键路径、TASK-001–TASK-064 全量任务卡、状态总表、执行约定、风险登记表 | 技术负责人 |

## 目录

1. 任务管理规范
2. V0.1 范围与任务映射
3. 里程碑与依赖总览
4. 测试用例编号规则
5. Sprint 0 任务详表（TASK-001–TASK-014）
6. Sprint 1 任务详表（TASK-015–TASK-028）
7. Sprint 2 任务详表（TASK-029–TASK-042）
8. Sprint 3 任务详表（TASK-043–TASK-056）
9. Sprint 4 任务详表（TASK-057–TASK-064）
10. 任务状态总表
11. 执行约定
12. 风险登记表
13. 变更记录
14. 验收自检清单

---

## 1. 任务管理规范

### 1.1 编号规则

1. **格式**：`TASK-` + 三位零填充序号，从 `TASK-001` 起递增至 `TASK-064`，共 64 条，**编号连续、无缺号、无空号、无重复**。
2. **编号即契约**：编号一旦分配，**不得重排、不得复用、不得删除**。任务完成/取消后编号仍保留在原位，用于追溯提交记录（`Refs: TASK-0xx`）、测试用例、文档引用与发布说明。
3. **Sprint 归属冻结**（基线 §12）：Sprint 0 = TASK-001 → TASK-014；Sprint 1 = TASK-015 → TASK-028；Sprint 2 = TASK-029 → TASK-042；Sprint 3 = TASK-043 → TASK-056；Sprint 4 = TASK-057 → TASK-064。跨 Sprint 的依赖必须显式写在"前置依赖"字段，并在 §3.4 说明。
4. **粒度**：一个任务 = 一个可独立验收的交付单元（通常 0.5–2 人日），对应一个分支/一次合并请求。任务的内部步骤写入"技术实现"，**不单独编号**；不允许把多个无依赖的交付物塞进同一任务，也不允许把同一交付物拆成互相空转的两个任务。
5. **编号引用**：代码中的临时标记必须带任务号（如 `// TODO(TASK-041): 补充错误态用例`）；提交信息 footer 使用 `Refs: TASK-0xx`；缺陷/风险登记到 §12 或任务报告时同时标注任务号。
6. **V0.1 冻结**：Sprint 0–4 开工期间不接受新增/删除任务编号。确需调整时按 §1.5 变更管理执行：由 Lead 评审、登记 ADR（若涉及基线）并在 §13 记录，通过"任务卡范围扩展/缩减说明"落地，**不产生新编号**。本文件只包含 TASK-001–TASK-064；V0.2+ 规划任务另行编号并单独成册，不在本文件范围。

### 1.2 固定字段（9 个）

基线 §12 规定每个任务字段固定为下表 9 项。所有任务卡按此顺序给出；字段缺失视为文档缺陷（§14 自检项）。

| # | 字段 | 填写要求 | 反例（禁止） |
|---|---|---|---|
| 1 | 任务 ID | `TASK-0xx`，与 §10 状态总表、§3 依赖图一致 | `TASK-1`、`task01`、重复编号 |
| 2 | 任务名称 | 与基线 §12 Sprint 0 表逐字一致（Sprint 0）；Sprint 1–4 使用本文定稿名称，一句话说明"做什么" | "优化一下"、"完善功能" |
| 3 | 需求描述 | 交付什么、为什么需要、对应 FR/基线章节；写清边界与不做项 | 只写"实现 X 功能"不写范围 |
| 4 | 技术实现 | 落地方式、关键类/文件、配置项、算法与约束；指向基线/架构文档的具体章节 | 空泛的"使用最佳实践" |
| 5 | 前置依赖 | 必须完成的前序 TASK 编号；无依赖写"无（Sprint 0 起点）"；只允许指向**编号更小**且真实存在的任务 | 依赖空号、依赖后续任务、依赖成环 |
| 6 | 修改文件 | 仓库相对路径清单（精确到文件）；新建文件标"新增"，修改既有文件标"修改" | 只写目录、"相关文件若干" |
| 7 | 验收标准 | 可勾选（`- [ ]`）、可观察、可执行；至少 3 条，覆盖功能/异常/约束；禁止"能用/正常/良好"等模糊词 | "功能可用"、"界面美观" |
| 8 | 测试用例 | 至少 1 条编号用例（`UT-/IT-/E2E-`，规则见 §4），并注明验证目标 | "自测通过"、无编号 |
| 9 | 当前状态 | 枚举：`TODO` / `IN_PROGRESS` / `BLOCKED` / `DONE`；本文全部为 `TODO` | "几乎完成"、"待验收"等非枚举值 |

> 设计补充：为保留基线 §12 Sprint 0 表的排期信息，任务卡标题下增加一行**排期元信息**（`Sprint / 预估 / 优先级`）。该行是辅助信息，不计入上述 9 个固定字段；优先级语义沿用 PRD §3.0（P0 = V0.1 发布阻断项，P1 = V0.1 计划交付项，削减须 Lead 书面决定并登记 CHANGELOG）。

### 1.3 状态定义与流转

| 状态 | 定义 | 进入条件 | 退出条件 |
|---|---|---|---|
| `TODO` | 未开工，尚未认领 | 任务卡评审通过且依赖未全部满足/未排到 | 认领并创建分支后转 `IN_PROGRESS` |
| `IN_PROGRESS` | 已认领、正在实现 | 依赖全部 `DONE`（或 Lead 批准的并行例外），分支已创建 | DoD 全部满足转 `DONE`；遇阻塞转 `BLOCKED` |
| `BLOCKED` | 被外部条件阻断，无法继续 | 存在明确阻塞项（环境/依赖/评审/上游缺陷），且已在任务卡记录原因、解除条件、预计解除时间与临时方案 | 阻塞解除后转 `IN_PROGRESS`；**不得**从 `BLOCKED` 直接转 `DONE` |
| `DONE` | 已按 DoD 完成并通过审查/验收 | 代码合并 + 测试通过 + 文档更新 + 审查通过（§1.4） | 验收回归失败时经 Lead 批准转回 `IN_PROGRESS`（reopen，记录原因） |

**允许的流转**：

```mermaid
stateDiagram-v2
    [*] --> TODO
    TODO --> IN_PROGRESS: 认领 + 依赖满足
    IN_PROGRESS --> BLOCKED: 记录阻塞原因/解除条件
    BLOCKED --> IN_PROGRESS: 阻塞解除
    IN_PROGRESS --> DONE: DoD 全部满足 + 审查通过
    DONE --> IN_PROGRESS: 验收回归（Lead 批准）
```

**禁止的流转**：`TODO → DONE`（跳步）、`BLOCKED → DONE`（跳过恢复）、无审查记录的 `IN_PROGRESS → DONE`。同一任务同一时刻只有一个责任人（owner）；转 `BLOCKED` 时必须写明"谁在等什么、什么时候能解除"。

### 1.4 完成定义（DoD）

任务标记 `DONE` 必须同时满足以下 4 类条件（缺一不可），并在任务报告中给出证据：

| # | DoD 条件 | 证据要求 |
|---|---|---|
| 1 | **代码完成** | 分支已合并到 `main`；改动文件与任务卡"修改文件"一致（允许增补，但必须在报告说明）；无遗留 `TODO(TASK-xxx)` 未登记项；`lint` + 类型检查 0 error |
| 2 | **测试通过** | 任务卡列出的 UT/IT/E2E 用例全部通过；`npm run verify` 与 `npm run test:server` 通过；新增/修改逻辑有对应测试；测试报告（通过/失败数、覆盖率变化）附在任务报告 |
| 3 | **文档更新** | 受影响的交付文档（API/ELECTRON/SECURITY/DEVELOPMENT 等）已同步更新；README/脚本帮助文本/代码注释与实际行为一致；本文件任务卡状态更新为 `DONE`（仅在合并后） |
| 4 | **审查通过** | 至少 1 名非作者完成代码审查（§11.3 清单逐项核对）；审查意见全部关闭或登记为后续任务；产品红线检查无违规 |

**按任务类型的补充要求**：

- 涉及 API/DB 的任务（005/006/007/017/018/023/025/026/027）：请求/响应、错误码、表结构/索引、迁移与 `API.md`/`DATABASE.md` 逐字一致。
- 涉及 Electron 的任务（009/011/012/043/045/047/051/052/057/058）：必须在真实 Windows 上执行一遍手工验证并截图/录屏留证；不得只在 DevTools 或单元测试中验证。
- 涉及安全的任务（008/015/016/049/051）：必须附"无明文 Key / 无 `setContentProtection(true)` / 无远程脚本"的静态检查证据（`rg` 检索结果或 `scripts/verify.ps1` 输出）。
- 涉及 UI 的任务（010/029–039/044–055）：必须覆盖加载态、空态、错误态三态；必须有中文错误提示 + 错误码 + 重试入口。

### 1.5 变更管理

| 变更类型 | 触发场景 | 流程 | 记录位置 |
|---|---|---|---|
| 任务字段变更 | 任务范围/验收标准/依赖需要调整 | 提出者在任务卡写明变更前后内容 → Lead 评审（影响 Sprint 范围时需产品负责人参与）→ 更新任务卡 → 通知下游任务 owner | §13 变更记录 + 任务卡 |
| 依赖变更 | 新发现依赖/依赖失效/顺序调整 | 必须验证"只依赖编号更小的任务且无环"→ Lead 批准 → 更新任务卡与 §3 依赖图 → 重排受影响 Sprint 的出口检查 | §13 + §3.4 |
| 范围削减 | Sprint 3 期末进度风险 | 按 PRD §3.0 P1 语义：Lead 在 Sprint 4 评审书面决定，登记 CHANGELOG 与发布说明，**不得静默删除** | CHANGELOG + §13 + 发布说明 |
| 基线冲突 | 实现与其他文档冲突/需要偏离基线 | 停止实现 → 以基线为准 → 在基线 §14 登记 ADR → 同步修改受影响文档 → 再继续实现 | 基线 §14 + §13 |
| 产品红线相关 | 任何需求/实现触及基线 §0 禁止能力 | **立即停止并升级 Lead**，不得"先实现再讨论"；确认违规的改动必须回滚 | §12 风险登记 + 任务报告 |

> 设计补充：任务卡在实现过程中允许"范围扩展"，但扩展部分必须满足：① 仍在同一任务的 DoD 内；② 不引入新的外部依赖；③ 在任务报告中单列"范围变化"；否则拆分为后续任务（V0.1 冻结期通过 V0.2 规划登记，不在本文件新增编号）。

---

## 2. V0.1 范围与任务映射

### 2.1 PRD 18 项能力 → TASK 编号与 Sprint 映射

PRD §3 把 V0.1 全部能力归并为 18 项功能需求（FR-001–FR-018）。下表是范围控制的唯一映射：**没有映射到任何 TASK 的 FR 视为范围遗漏；被 TASK 覆盖但不在表中的能力视为范围蔓延**。

| FR | 能力 | 优先级 | 主责 Sprint | 对应 TASK 编号 | 出口验收（摘要） |
|---|---|---|---|---|---|
| FR-001 | Monorepo 工程与构建骨架 | P0 | Sprint 0 | TASK-001、002、003、004、013 | `npm ci` 成功，根脚本齐全，目录/锁版与基线 §3 一致 |
| FR-002 | 主窗口与单实例 | P0 | Sprint 0（Sprint 3 打磨） | TASK-009、011、047、052 | 1280×820 主窗口按 §4 顺序出现；二次启动聚焦已有实例；几何持久化 |
| FR-003 | 页面结构与路由 | P0 | Sprint 0（Sprint 2/3 补全） | TASK-010、037、041、048、050、055 | 六个 hash 路由可达；加载/空/错误三态；非法路由回 `/` |
| FR-004 | 本地 HTTP 服务 | P0 | Sprint 0 | TASK-005、006、008 | 仅 127.0.0.1；`X-ICP-Token` 鉴权；统一响应/错误码/traceId |
| FR-005 | SQLite 本地存储 | P0 | Sprint 0 | TASK-007 | 7 张 V0.1 表 + 索引可用；重启数据不丢；WAL/池参数生效 |
| FR-006 | Flyway 数据库迁移 | P0 | Sprint 0 | TASK-007 | V1/V2 首次执行、二次跳过、失败拒启（`DB_MIGRATION_FAILED`） |
| FR-007 | 自动启动/托管 Java 服务 | P0 | Sprint 0 | TASK-011、042 | 健康检查就绪；崩溃重启 ≤3 次；退出无残留进程 |
| FR-008 | AI Provider Adapter | P0 | Sprint 1 | TASK-019、020、021、022、028 | 三协议流式归一化；重试/超时/取消符合基线 §8 |
| FR-009 | 多供应商/多模型配置管理 | P0 | Sprint 1（Sprint 2/3 UI） | TASK-017、018、023、025、037、038、049 | 5 个内置供应商；CRUD/测试/同步/默认模型；Key 掩码 |
| FR-010 | Windows 安全密钥管理 | P0 | Sprint 1 | TASK-015、016、017、049 | Key 仅存 CredMan/DPAPI；全链路无明文；降级状态可见 |
| FR-011 | AI 问答 | P0 | Sprint 1 + Sprint 2 | TASK-024、026、027、030、035、036、038、039 | 提问→会话→消息→错误映射闭环；上下文装配符合 §8 |
| FR-012 | SSE 流式回答 | P0 | Sprint 1 + Sprint 2 | TASK-027、029、030、036、053 | 6 类事件（start/delta/reasoning/usage/done/error）齐全；取消/错误/部分内容保留 |
| FR-013 | 悬浮窗 | P1 | Sprint 3 | TASK-043、044、051、053 | 置顶/拖拽/透明度/隐藏；尺寸 520×420（380×260–900×720）；无幽灵模式 |
| FR-014 | 全局快捷键 | P1 | Sprint 3 | TASK-045、046 | 默认两键可用、可改、冲突可见并可回滚 |
| FR-015 | 历史会话 | P0 | Sprint 2 | TASK-026、033、034、039 | 搜索/置顶/归档/改名/删除/清空持久化；分页正确 |
| FR-016 | Markdown 渲染 | P0 | Sprint 2 | TASK-031 | 代码高亮 + DOMPurify 清洗；无 XSS、无远程图片 |
| FR-017 | 复制答案 | P1 | Sprint 2 | TASK-032 | Electron clipboard 主通道 + `navigator.clipboard` 降级均可用并有反馈 |
| FR-018 | Windows 安装包 | P0 | Sprint 0 骨架 + Sprint 4 | TASK-012、057、058、062、063 | NSIS 安装/卸载冒烟全通过；未签名说明可见；卸载保留数据 |

### 2.2 用户场景 → 任务映射

| 场景（PRD §2） | V0.1 产品形态 | 支撑任务 | 说明 |
|---|---|---|---|
| S1 AI 模拟面试 | 问答形态（`scene=QA`，`QA_DEFAULT` 模板），模拟面试流程 V0.2 | TASK-024、027、030、031、036、039 | `MOCK_INTERVIEWER` 仅种子写入，V0.1 不提供流程入口（基线 §6.2） |
| S2 明确授权下的实时辅助 | 悬浮窗 + 全局快捷键 + 常显"AI 辅助"标识 | TASK-043、044、045、046、051、052 | 不隐藏窗口/进程、不启用 `setContentProtection`（红线 R-02/R-05） |
| S3 AI 笔试训练 | 问答形态（`scene=QA`），代码高亮/复制/历史回看 | TASK-030、031、032、033、034 | 不做题库/计时/判题/OCR（基线 §0、ADR-015） |
| S4 个人面试知识库 | 本地 SQLite 会话沉淀 + 搜索/置顶/归档 | TASK-007、026、033、034 | 不做文档导入/RAG/云同步；`V3__knowledge_base.sql` 仅规划 |
| 全部场景（平台底座） | 工程、服务、存储、安全、设置、打包 | TASK-001–023、025、035–042、047–050、055–064 | — |

### 2.3 明确不在 V0.1 范围的能力（范围守卫）

| 能力 | 基线依据 | V0.1 处理 | 规划位置 |
|---|---|---|---|
| AI 模拟面试流程（状态机/评分） | 基线 §0、PRD §2.2 | 不实现 | V0.2（`V4__mock_interview.sql` 规划中，V0.1 不创建） |
| 知识库 / RAG / 向量检索 | 基线 §0、PRD §2.5 | 不实现 | V0.3（`V3__knowledge_base.sql` 规划中，V0.1 不创建） |
| 笔试专项（题库/计时/判题） | 基线 §0 | 不实现 | V0.3 |
| 云同步 / 账号体系 / 遥测 | 基线 §0、§9 | 不实现 | 无排期（产品红线：本地优先） |
| 多语言 UI | 基线 §0 | 不实现（`app.language=zh-CN`） | 后续版本 |
| macOS / Linux | 基线 §0、§1 | 不实现 | 后续版本 |
| 自动更新 / 增量升级 | 基线 §9.10、§11 | 不实现 | 后续版本 |
| 代码签名 | ADR-011 | 不实现（未签名，SmartScreen 提示属预期） | 后续发布工程 |
| 截屏/OCR/进程注入/键鼠模拟/窗口隐藏 | 基线 §0 产品红线 | **永久禁止**，任何任务不得实现 | 无（红线） |

### 2.4 覆盖核对规则

- 每个 FR 至少映射 1 个任务；每个任务至少回指 1 个 FR（§10 状态总表"需求"列）。
- TASK-001–TASK-064 中不允许存在"无需求来源"的任务；测试/收口类任务（028/040/042/059/060/064）回指其服务的 FR 集合。
- 每完成一个 Sprint，由 Lead 按本表核对"FR → TASK → 状态"，缺口写入 §12 进度风险并调整排期。

---

## 3. 里程碑与依赖总览

### 3.1 Sprint 目标、范围与出口标准

Sprint 目标列**逐字引用基线 §12**；出口标准是本 Sprint 结束时必须全部通过的可验证条件。

| Sprint | 任务范围（基线 §12） | 目标（基线 §12，逐字） | 出口标准 | 预估人日 | 相对周次 |
|---|---|---|---|---|---|
| Sprint 0 | TASK-001 → TASK-014 | 仓库/环境/后端骨架/Flyway/Electron 骨架/托管 Java/打包骨架/冒烟 | 干净环境 `npm ci` → 构建 jar/JRE/安装包 → 安装启动 → `/health` UP → 7 表迁移成功 → 退出无残留；`verify.ps1`/`smoke.ps1` 可执行 | 13 | W1–W2 |
| Sprint 1 | TASK-015 → TASK-028 | 凭据管理、供应商与模型 CRUD、AI 适配器 + 测试桩、SSE 服务端、设置/提示词 | 供应商/模型 CRUD 与凭据读写闭环；三协议适配器通过 `HttpServer` 桩测试；`POST /api/v1/chat/completions` 产出 6 类 SSE 事件且消息落库；取消/错误路径通过 | 19 | W2–W5 |
| Sprint 2 | TASK-029 → TASK-042 | 问答 UI、Markdown/复制、历史会话、错误处理、单测/E2E 覆盖 | 主窗口完成"选模型→提问→流式渲染→Markdown/复制→历史回看"闭环；错误态/空态齐全；前端单测 + Playwright E2E 关键链路通过 | 13.5 | W5–W7 |
| Sprint 3 | TASK-043 → TASK-056 | 悬浮窗、快捷键、托盘、主题、供应商 UI、性能与体验优化 | 悬浮窗/快捷键/托盘/主题/供应商 UI 全部可用并回归通过；性能基线达标；无红线违规；Sprint 3 回归矩阵通过 | 15 | W7–W9 |
| Sprint 4 | TASK-057 → TASK-064 | 打包与安装验证、测试收口、文档更新、CHANGELOG、用户使用说明、V0.1 验收 | 安装包在 Win11（Win10 若可得）安装/卸载冒烟全通过；测试收口（覆盖率/缺陷登记）；文档终稿一致；CHANGELOG/用户说明交付；V0.1 验收通过 | 8.5 | W9–W10 |

**里程碑**：

| 里程碑 | 达成任务 | 达成条件 | 验证方式 |
|---|---|---|---|
| M0 可安装骨架 | TASK-014 | Sprint 0 出口标准全部满足 | `scripts/smoke.ps1` + 安装包实机 |
| M1 后端 AI 闭环 | TASK-028 | 凭据/供应商/模型/适配器/SSE 服务端完成并通过集成测试 | `npm run test:server` + 手工 curl SSE |
| M2 问答主链路 | TASK-042 | 主窗口问答闭环 + 历史 + 单测/E2E 通过 | E2E 套件 + 覆盖率报告 |
| M3 桌面体验完整 | TASK-056 | 悬浮窗/快捷键/托盘/主题/供应商 UI 完成并通过回归 | Sprint 3 回归矩阵 |
| M4 V0.1 可发布 | TASK-064 | 基线 §11 冒烟清单全通过、文档一致、无阻断缺陷 | 发布检查单 + 验收记录 |

### 3.2 里程碑依赖图与关键路径

> 说明：下图为**里程碑级**依赖与关键路径（粗线），完整 64 条任务的依赖见 §5–§9 各任务卡；图中仅画关键节点，避免成为难以维护的"毛线球"。

```mermaid
flowchart LR
    subgraph S0["Sprint 0 · TASK-001–014"]
        T001["TASK-001<br/>仓库初始化"] --> T003["TASK-003<br/>工作区锁定"]
        T003 --> T005["TASK-005<br/>后端骨架"]
        T005 --> T006["TASK-006<br/>统一基础设施"]
        T006 --> T007["TASK-007<br/>SQLite+Flyway"]
        T003 --> T009["TASK-009<br/>Electron 骨架"]
        T005 --> T008["TASK-008<br/>令牌过滤器"]
        T008 --> T011["TASK-011<br/>托管 Java"]
        T009 --> T011
        T011 --> T012["TASK-012<br/>打包骨架"]
        T012 --> T014["TASK-014<br/>Sprint 0 验收"]
    end
    subgraph S1["Sprint 1 · TASK-015–028"]
        T015["TASK-015<br/>CredMan"] --> T019["TASK-019<br/>适配器接口"]
        T019 --> T020["TASK-020<br/>OpenAI 适配器"]
        T020 --> T027["TASK-027<br/>SSE 服务端"]
        T027 --> T028["TASK-028<br/>AI/SSE 集成测试"]
    end
    subgraph S2["Sprint 2 · TASK-029–042"]
        T029["TASK-029<br/>HTTP/SSE 客户端"] --> T030["TASK-030<br/>问答主界面"]
        T030 --> T033["TASK-033<br/>历史会话"]
        T033 --> T042["TASK-042<br/>Playwright E2E"]
    end
    subgraph S3["Sprint 3 · TASK-043–056"]
        T043["TASK-043<br/>悬浮窗"] --> T045["TASK-045<br/>全局快捷键"]
        T045 --> T056["TASK-056<br/>Sprint 3 回归"]
    end
    subgraph S4["Sprint 4 · TASK-057–064"]
        T057["TASK-057<br/>构建流水线"] --> T058["TASK-058<br/>安装/卸载验证"]
        T058 --> T063["TASK-063<br/>V0.1 验收"]
        T063 --> T064["TASK-064<br/>发布归档"]
    end
    T007 --> T015
    T027 --> T029
    T042 --> T056
    T056 --> T057
    T014 -.-> T042
    classDef critical fill:#ffe6e6,stroke:#cc0000,stroke-width:2px;
    class T001,T003,T005,T006,T007,T015,T019,T020,T027,T029,T030,T033,T042,T056,T057,T058,T063,T064 critical;
```

> 设计补充：`T014 -.-> T042` 表示 Sprint 0 的"可安装可启动"骨架是 E2E 自动化的环境前提（弱依赖，不阻塞 Sprint 2 编码，只阻塞 E2E 用例执行）。

**关键路径**（严格沿直接依赖边，累计 22 人日）：

```text
TASK-001(1d) → TASK-003(0.5d) → TASK-005(1d) → TASK-006(1d) → TASK-007(1.5d)
→ TASK-015(1.5d) → TASK-019(1.5d) → TASK-020(1.5d) → TASK-027(2d) → TASK-029(1d)
→ TASK-030(1.5d) → TASK-033(1d) → TASK-042(1.5d) → TASK-056(1.5d) → TASK-057(1d)
→ TASK-058(1.5d) → TASK-063(1d) → TASK-064(0.5d)
```

**关键路径说明**：

1. 关键路径由"**工程底座 → 后端能力 → 流式问答 → 前端主链路 → 集成回归 → 安装验收**"串联而成，任何一环延期都会直接推迟 M4；其中 TASK-027（SSE 服务端）与 TASK-030（问答主界面）是**串行瓶颈最深的两跳**，必须优先保障人手与评审资源。
2. 路径上有 4 个"必须一次做对"的质量门：TASK-007（迁移与 SQLite 参数，返工代价最高）、TASK-019（适配器接口与异常归一化，返工波及三个适配器）、TASK-027（SSE 事件协议，返工波及前端解析与 E2E）、TASK-058（安装/卸载闭环，返工直接推迟发布）。
3. **非关键路径但高风险的分支**：TASK-012（打包骨架，JRE/jlink 风险）、TASK-023（探针与模型同步，依赖真实供应商行为）、TASK-049（供应商 UI，含 Key 掩码与安全校验）、TASK-054（性能优化，指标不达标需回退范围）。这些分支不压缩关键路径，但失败会触发 §12 风险升级。
4. **可并行的独立性**：TASK-002/004 与 003 可并行；TASK-009/010 与 005–007 可并行（前端不依赖后端具体实现，只依赖 IPC 契约与 API 契约）；TASK-020/021/022 三适配器可由 1–2 人并行；TASK-033–039 之间的 UI 任务在 TASK-030 完成后大部分可并行。

**并行策略（按 2 名开发）**：

- 开发 A（后端主线）：005 → 006 → 007 → 008 → 015 → 016 → 017 → 018 → 019 → 020 → 023 → 024 → 025 → 026 → 027 → 028。
- 开发 B（桌面/前端主线）：009 → 010 → 011（与 A 的 008 联调）→ 012 → 013 → 029 → 030 → 031 → 032 → 035 → 036 → 037 → 038 → 039 → 040 → 041 → 042。
- 共同任务：001/002/003/004 由 A/B 结对完成（1 天内）；014、043–056、057–064 由两人按任务卡分工，Lead 负责评审与验收。

> 设计补充：若只有 1 名开发，排期按关键路径串行 + 非关键分支后置，预计 10–12 周；若 3 人，可把 021/022/049/053/054 分给第三人，压缩到 7 周左右。以上为排期参考，**不作为承诺**，实际以 Sprint 评审为准。

### 3.3 依赖规则

1. **只能依赖编号更小的任务**：所有"前置依赖"必须指向已存在且编号更小的 TASK；禁止依赖自身、后续任务或空号。
2. **无环**：依赖图必须是 DAG；新增/调整依赖时用 §14 自检项 5 的方法做一次拓扑检查。
3. **跨 Sprint 依赖必须显式**：如 TASK-015 依赖 TASK-007、TASK-029 依赖 TASK-027、TASK-042 依赖 TASK-033；这些依赖已在对应任务卡写明，不得隐含。
4. **弱依赖标注**：非硬性阻塞但影响验证时（如 TASK-014 对 TASK-042 的 E2E 环境前提），在任务卡以"（弱依赖）"标注，并在 §3.2 图中用虚线表示。
5. **依赖不满足时的处理**：不得"先写代码等依赖"，应转 `BLOCKED` 并说明；确需并行（例如前端按 API 契约先行），必须由 Lead 批准并在任务卡记录"契约版本"（引用 `packages/shared/src/api.ts` 的提交）。

### 3.4 工时、缓冲与排期假设

| 项目 | 数值 | 说明 |
|---|---|---|
| Sprint 0 合计 | 13 人日 | 基线 §12 固定预估逐项相加（1+0.5+0.5+0.5+1+1+1.5+0.5+1.5+1+1.5+1.5+0.5+0.5） |
| Sprint 1 合计 | 19 人日 | 本文定稿预估（14 条任务） |
| Sprint 2 合计 | 13.5 人日 | 本文定稿预估（14 条任务） |
| Sprint 3 合计 | 15 人日 | 本文定稿预估（14 条任务） |
| Sprint 4 合计 | 8.5 人日 | 本文定稿预估（8 条任务） |
| **总工时** | **69 人日（不含缓冲）** | 2 人并行约 35 个工作日 |
| Sprint 内缓冲 | 每 Sprint 预留 15% | 用于联调、缺陷修复与评审往返；缓冲不用于新增范围 |
| Sprint 4 前集成缓冲 | 2 人日 | 置于 TASK-056 与 TASK-057 之间，吸收 Sprint 1–3 的集成缺陷 |
| 总计（含 20% 缓冲） | 约 83 人日 | 2 人并行约 8–9 周（W1–W9，含 W10 发布收口） |

> 设计补充：以上周次为相对周次（W1 = Sprint 0 第一周），**不以绝对日期承诺**；实际哪天开工、哪天发布由 Sprint 评审决定。若实际进度与排期偏差超过 20%，Lead 必须更新本表并在 §13 登记。

---

## 4. 测试用例编号规则

### 4.1 用例类型与执行层次

| 前缀 | 类型 | 覆盖对象 | 执行工具/方式 | 通过标准 |
|---|---|---|---|---|
| `UT-` | 单元测试 | 单类/单函数/单组件；不含真实 IO 与真实网络 | JUnit 5.12.2（后端）、Vitest 5.1.2 + jsdom（前端） | 断言通过；无依赖外部服务的偶然失败 |
| `IT-` | 集成测试 | Spring 上下文 + SQLite/Flyway/MyBatis + `HttpServer` 模拟上游 + 脚本级校验；Electron 主进程模块与真实文件系统 | `@SpringBootTest` + JUnit；PowerShell 脚本断言；Node 侧集成测试 | 真实组件组合通过；不依赖真实 AI Key（外部上游一律用 `com.sun.net.httpserver.HttpServer` 桩） |
| `E2E-` | 端到端测试 | 真实 Electron 应用（安装包或 dev 构建）的完整用户链路 | Playwright 1.65.1（`@playwright/test`）+ `scripts/smoke.ps1` 手工辅助 | 链路通过且退出后无残留进程；日志落盘可查 |

### 4.2 编号格式与模块码

**格式**：本文任务卡采用**任务归属编号** `<类型>-<模块码>-<三位序号>`（如 `UT-CRED-001`、`IT-SSE-002`、`E2E-CHAT-001`），用于把测试点绑定到具体任务；**执行与报告以 TEST-PLAN.md 的全局顺序编号为准**（`UT-001..UT-069`、`IT-001..IT-030`、`E2E-001..E2E-011`），两套编号按"任务 ↔ 模块"映射对应（见 §4.3）。

- 序号在**同一"类型 + 模块码"**内从 `001` 递增；跨 Sprint 继续累加，不按 Sprint 重置。
- 模块码为大写缩写，只能取下表已登记值；新增模块码必须先更新本文 §4.2 与 §13，再在 TEST-PLAN.md 中使用。
- 用例 ID 一旦在 TEST-PLAN.md 建立条目，含义不得改变（可细化步骤、增加断言，不可改指其他验证目标）。

| 模块码 | 含义 | 主要负责任务 |
|---|---|---|
| `REPO` | 仓库/目录/工程规范 | TASK-001、002 |
| `ROOT` | 根工作区与依赖锁定 | TASK-003 |
| `ENV` | 环境自检脚本 | TASK-004 |
| `SRV` | 后端骨架与启动 | TASK-005 |
| `COMMON` | ApiResponse/ErrorCode/异常/traceId/日志 | TASK-006 |
| `DB` | SQLite/Flyway/MyBatis | TASK-007 |
| `SEC` | 令牌过滤器/CORS | TASK-008 |
| `ELEC` | Electron 骨架/preload/window-state | TASK-009 |
| `UI` | 前端基座/路由/布局/空态 | TASK-010、041、055 |
| `HOST` | 托管 Java 服务/端口/令牌/健康/退出 | TASK-011 |
| `BUILD` | 构建脚本/electron-builder/版本一致性 | TASK-012、057、058、064 |
| `SMOKE` | verify/smoke 脚本 | TASK-013 |
| `CRED` | 凭据服务/DPAPI/掩码 | TASK-015、016 |
| `PROV` | 供应商 CRUD | TASK-017 |
| `MODEL` | 模型 CRUD/同步/聚合 | TASK-018 |
| `AI` | 适配器接口/探针/集成测试 | TASK-019、023、028 |
| `OPENAI` | OpenAI 兼容协议适配器 | TASK-020 |
| `ANTHROPIC` | Anthropic 协议适配器 | TASK-021 |
| `GEMINI` | Gemini 协议适配器 | TASK-022 |
| `PROMPT` | 提示词模板/上下文装配/Token 估算 | TASK-024 |
| `SET` | 设置服务与设置 UI | TASK-025、037、050 |
| `SESS` | 会话/消息服务与自动标题 | TASK-026、039 |
| `SSE` | SSE 服务端与事件协议 | TASK-027 |
| `HTTP` | 前端 HTTP 客户端与 SSE 解析 | TASK-029 |
| `CHAT` | 问答 UI/流式状态机/自动滚动 | TASK-030、035、038、053 |
| `MD` | Markdown/高亮/XSS 清洗 | TASK-031 |
| `COPY` | 复制答案 | TASK-032 |
| `HIST` | 历史会话 | TASK-033、034 |
| `ERR` | 错误处理与文案映射 | TASK-036 |
| `UITEST` | 关键组件测试 | TASK-041 |
| `COV` | 覆盖率门禁 | TASK-040、059 |
| `WIN` | 窗口/标题栏/启动画面/透明度/置顶 | TASK-043、051、052 |
| `FLOAT` | 悬浮窗页面 | TASK-044 |
| `SHORT` | 快捷键 | TASK-045、046 |
| `TRAY` | 系统托盘 | TASK-047 |
| `THEME` | 主题 | TASK-048 |
| `PROVUI` | 供应商与模型管理 UI | TASK-049 |
| `PERF` | 性能基线 | TASK-054 |
| `DOC` | 文档与发布说明一致性 | TASK-060、061、062、064 |

**E2E 流程码**（`E2E-<流程码>-<序号>`）：

| 流程码 | 覆盖链路 | 主要任务 |
|---|---|---|
| `APP` | 启动/单实例/健康/退出/无残留/日志 | TASK-009、042 |
| `UI` | 六路由可达与布局、空态/引导态/离线态 | TASK-010、055 |
| `HOST` | 后端就绪状态与退出编排 | TASK-011 |
| `CHAT` | 提问→流式渲染→Markdown→复制→切换模型 | TASK-030、032、038、053 |
| `HIST` | 历史列表→搜索→打开→置顶/归档/删除 | TASK-033、034 |
| `SET` | 设置保存/重载/目录入口 | TASK-037、050 |
| `PROV` | 新增供应商→测试连通→同步模型→Key 掩码 | TASK-049 |
| `FLOAT` | 悬浮窗显示/拖拽/透明度/置顶/隐藏/提问 | TASK-043、044、051 |
| `SHORT` | 默认快捷键呼出/改键/冲突回滚 | TASK-045、046 |
| `TRAY` | 托盘菜单三入口 | TASK-047 |
| `THEME` | 主题切换与重启保持 | TASK-048 |
| `WIN` | 自绘标题栏/启动画面/无远程加载 | TASK-052 |
| `PKG` | 安装→启动→卸载保留数据→敏感文件扫描 | TASK-012、057、058 |
| `SMOKE` | 打包后冒烟脚本 | TASK-013 |
| `REG` | 跨 Sprint 回归矩阵 | TASK-056、059 |
| `ACCEPT` | V0.1 验收冒烟清单 | TASK-014、063 |
| `USER` | 用户说明/授权声明可见性 | TASK-062 |

### 4.3 分配与所有权规则（与 TEST-PLAN.md 的对接约定）

1. **执行编号以 TEST-PLAN.md 为准**：TEST-PLAN.md 采用全局顺序编号 `UT-001..UT-069`、`IT-001..IT-030`、`E2E-001..E2E-011`（同一编号全局唯一）；本文任务卡中的 `UT-/IT-/E2E-<模块码>-<序号>` 是**任务归属维度的辅助编号**，用于把测试点绑定到任务，不直接作为执行/报告编号。
2. **前缀 → TEST-PLAN 编号范围映射**（精确到单条用例的映射由 **TASK-059** 落盘为 `docs/reports/TEST-MAPPING-0.1.0.md`，**TASK-060** 复验；该文件为报告产物，不计入基线 §13 的 12 份交付文档）：

| 本文任务归属编号前缀 | 对应 TEST-PLAN 编号范围 | 用例类别 | 覆盖内容 |
|---|---|---|---|
| `UT-REPO-/ROOT/ENV/SRV/COMMON/DB/SEC/ELEC/HOST/BUILD/SMOKE-*` | `UT-001..UT-069` 中的对应条目 | 单元/脚本检查 | Sprint 0 工程、后端基础设施、Electron 骨架、打包脚本 |
| `UT-CRED-*`、`UT-PROV-*`、`UT-MODEL-*` | `UT-001..UT-020` | 单元 | 供应商/模型/凭据服务 |
| `UT-AI-*`、`UT-OPENAI-*`、`UT-ANTHROPIC-*`、`UT-GEMINI-*`、`UT-SSE-*` | `UT-021..UT-048` | 单元 | 三协议适配器、事件归一化、取消、提示词装配、Token 估算 |
| `UT-PROMPT-*`、`UT-SET-*`、`UT-SESS-*` | `UT-043..UT-054` | 单元 | 提示词/设置/会话服务 |
| `UT-HTTP-*`、`UT-CHAT-*`、`UT-MD-*`、`UT-ERR-*`、`UT-COPY-*`、`UT-HIST-*`、`UT-UI-*`、`UT-WIN-*`、`UT-FLOAT-*`、`UT-SHORT-*`、`UT-TRAY-*`、`UT-THEME-*`、`UT-PROVUI-*`、`UT-UITEST-*`、`UT-COV-*` | `UT-055..UT-069`（前端解析/状态机/Markdown/文案）及 TEST-PLAN 组件/窗口类条目 | 单元/组件 | 渲染层解析、状态机、清洗、错误文案、E2E 配套 |
| `IT-*` | `IT-001..IT-030` | 集成 | DB/鉴权/CORS/CRUD/SSE/状态机/优雅关闭 |
| `E2E-*` | `E2E-001..E2E-011` | E2E | 安装/窗口/Java 托管/悬浮窗/快捷键/持久化/退出 |
| 安全类补充（凭据脱敏、鉴权、日志等，如 TASK-015/016/036 的任务归属用例） | `ST-001..ST-034` | 安全验收 | 由 TASK-059 在 TEST-MAPPING 中给出与 UT/IT 的对应关系 |

3. **映射规则**：任务卡列出的每个测试点（按模块码）在 TEST-PLAN.md 中按其用例表登记（同一验证目标可对应 TEST-PLAN 的一条或多条用例）；执行、覆盖率与缺陷报告引用 TEST-PLAN.md 编号，任务报告可同时标注两套编号（如 `UT-CRED-001 → UT-015`）。映射由任务责任人在任务报告中维护，TEST-PLAN.md 维护人复核；不一致时以 TEST-PLAN.md 为准并回填本文任务卡。
4. **E2E 流程用例（REG/ACCEPT/USER）落地与登记**：`E2E-REG-*`（Sprint 3 回归、全量回归）、`E2E-ACCEPT-*`（Sprint 0 验收、V0.1 验收、红线核验）、`E2E-USER-*`（用户说明/授权声明可见性）由 **TASK-042** 落地 Playwright 基础设施（TASK-042 之前为手工执行），并在 **TEST-PLAN.md §13.4**（E2E 执行登记）逐条登记：用例号、所属 TASK、执行方式（手工/自动化）、前置环境；精确映射同样由 TASK-059 落盘到 `docs/reports/TEST-MAPPING-0.1.0.md`。
5. **新增模块/流程码**：仅影响本文任务归属编号，须更新 §4.2 与 §13；TEST-PLAN.md 新增用例按其 `UT-/IT-/E2E-<三位序号>` 规则追加，并回填任务卡映射。
6. **覆盖率门槛**：以后端 JaCoCo 0.8.16、前端 Vitest coverage 的报告为准，具体阈值（行/分支）由 TEST-PLAN.md 定义；TASK-040 与 TASK-059 执行时若 TEST-PLAN.md 尚未给出数值，以 Lead 在开工当日书面确认的阈值写入任务报告并登记 §13，**不得在任务中自行放宽**。
7. **执行时机**：E2E 用例在 TASK-042 之前可人工执行（任务卡标注"手工，TASK-042 后自动化"）；TASK-042 之后新增/修改 E2E 必须进 `npm run test:e2e` 套件（该脚本为 TASK-042 追加，不改变基线 §11 的 11 个根脚本集合）。
8. **不使用真实 Key 的门槛**：所有 IT/E2E 默认使用 `HttpServer` 桩或 TEST-PLAN.md 定义的 mock 上游；只有"供应商真实连通"类手工验证（TASK-023/049/063）允许使用用户自己的 Key，且验证后必须删除/轮换，不得写入任何仓库文件或截图。

---

## 5. Sprint 0 任务详表（TASK-001–TASK-014）

**Sprint 目标（基线 §12，逐字）**：仓库/环境/后端骨架/Flyway/Electron 骨架/托管 Java/打包骨架/冒烟。

**Sprint 0 出口标准**：干净环境执行 `npm ci` → `npm run build:server` → `npm run build:jre` → `npm run build:installer` → 安装 → 启动 → `GET /api/v1/health` 200（`status=UP`、`db=UP`）→ SQLite 迁移成功（7 表 + 索引 + 种子）→ 退出后无残留 `java.exe`/`electron.exe` → `scripts/verify.ps1` 与 `scripts/smoke.ps1` 可执行并以退出码表达结果。

### 5.0 Sprint 0 开工前检查与可立即开工清单

开工前确认（与基线 §1 实测环境一致，逐项复核后勾选）：

- [ ] 工作目录为 `C:\Users\Lenovo\Desktop\ms`，其中仅有 `docs/`（其他文档正在并行撰写），无 `.git`、无 `node_modules`、无构建产物。
- [ ] Node.js v24.18.0、npm 11.16.0、Temurin JDK 21.0.12.1（`JAVA_HOME` 已设置）、Maven 3.10.0、Git 2.53.0 可用。
- [ ] 确认不使用 pnpm（ADR-001）、不安装需要本地编译的 Node 原生模块（本机无 VS Build Tools/Windows SDK）。
- [ ] 确认 `docs/_design-baseline.md` 为唯一事实来源，任何实现疑问先查基线再开工。
- [ ] 确认产品红线（基线 §0）：本 Sprint 不做任何截屏/OCR/进程注入/窗口隐藏/反监考能力。

**可立即开工的任务与顺序**（依赖已满足即可并行）：

| 顺序 | 任务 | 可开工条件 | 首个验证动作 | 建议负责人 |
|---|---|---|---|---|
| 1 | TASK-001 | 无依赖 | `git init` 后 `git status` 干净、目录树与基线 §3 对齐 | 开发 A |
| 2 | TASK-002、TASK-003、TASK-004 | TASK-001 完成 | `.nvmrc`/`package.json` 存在；`scripts/check-env.ps1` 可运行 | 开发 B（002/004）、开发 A（003） |
| 3 | TASK-005、TASK-009 | TASK-003 完成 | `mvn -f apps/server/pom.xml spring-boot:run` 的 `/health` 200；`electron-vite dev` 主窗口出现 | 开发 A（005）、开发 B（009） |
| 4 | TASK-006、TASK-008、TASK-010 | 005 或 009 完成 | 统一响应结构 curl 验证；六路由可达 | A（006/008）、B（010） |
| 5 | TASK-007、TASK-011 | 006 或 （005+008+009）完成 | 迁移测试通过；后端 READY 后主窗口加载 | A（007）、B（011） |
| 6 | TASK-012、TASK-013 | TASK-011 完成 | 首次安装包产出并安装启动；`verify.ps1` 通过 | A（012）、B（013） |
| 7 | TASK-014 | TASK-001–013 全部 DONE | 全链路冒烟通过并留证 | Lead + A/B |

> 说明：基线 §12 的 Sprint 0 清单是**固定清单**，上表只调整并行顺序，不改变编号、名称、依赖与预估。前置依赖以各任务卡"前置依赖"字段为准。

---

### TASK-001 仓库初始化与 Monorepo 目录骨架（git init、目录、.gitignore/.editorconfig、README）

> Sprint 0 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-001
- **任务名称**：仓库初始化与 Monorepo 目录骨架（git init、目录、.gitignore/.editorconfig、README）
- **需求描述**：在空目录 `C:\Users\Lenovo\Desktop\ms` 建立 Git 仓库与与基线 §3 完全一致的 Monorepo 目录骨架，创建 `.gitignore`、`.editorconfig`、`README.md`，确认默认分支 `main`。本任务只做"骨架与规则文件"，不写业务代码、不安装依赖、不创建 `package.json`（分别属 TASK-002/003）。对应 FR-001、基线 §3。
- **技术实现**：
  - `git init`（默认分支 `main`），配置 `user.name`/`user.email`（若本机已配置则复用），首次提交为骨架提交。
  - 按基线 §3 创建目录：`apps/desktop/{electron/{main/{windows,backend,ipc,security,store},preload},src/{router,layouts,views,components,stores,services,composables,styles,types},resources}`、`apps/server/src/main/java/com/interviewcopilot`、`apps/server/src/main/resources`、`packages/shared/src`、`scripts`、`docs`、`dist`（不提交）。空目录用 `.gitkeep` 占位，避免 Git 不跟踪空目录。
  - `.gitignore` 覆盖：`node_modules/`、`dist/`、`build/`、`out/`、`target/`、`*.log`、`*.db`、`*.db-wal`、`*.db-shm`、`.env*`、`.idea/`、`.vscode/`（只忽略个人配置，不含共享 settings）、`*.local`、`coverage/`、`test-results/`。
  - `.editorconfig`：UTF-8、LF、`charset=utf-8`、`insert_final_newline=true`；Markdown/Java 4 空格、TS/JS/Vue/JSON/YAML 2 空格；`end_of_line=lf`。
  - `README.md`：项目定位（本地优先、透明合规）、快速启动占位（指向 `docs/DEVELOPMENT.md`）、目录说明、文档索引（指向 `docs/`，并注明"部分文档并行撰写中"）、产品红线声明（AI 辅助需授权、不做隐藏/反监考能力）。
- **前置依赖**：无（Sprint 0 起点）
- **修改文件**：
  - `README.md`（新增）
  - `.gitignore`（新增）
  - `.editorconfig`（新增）
  - `apps/desktop/.gitkeep`、`apps/server/.gitkeep`、`packages/shared/.gitkeep`、`scripts/.gitkeep`（新增，用于保留目录）；`dist/` 为构建产物目录且已被 `.gitignore` 忽略，因此**不创建** `dist/.gitkeep`（避免"忽略目录又保留空目录"的规则冲突；需 `dist/` 目录时由构建脚本创建）
  - `.git/`（`git init` 生成，不纳入交付清单）
- **验收标准**：
  - [ ] `git rev-parse --is-inside-work-tree` 返回 `true`，默认分支为 `main`，首次提交后 `git status` 干净。
  - [ ] 目录树与基线 §3 的顶层结构与 `apps/desktop`、`apps/server`、`packages/shared` 子目录逐项一致（人工对照 + 目录清单留存于任务报告）。
  - [ ] `.gitignore` 对 `node_modules/`、`dist/`、`build/`、`out/`、`target/`、`*.log`、`*.db` 等模式生效（`git check-ignore -v` 逐项验证）。
  - [ ] `.editorconfig` 对 `.ts`/`.vue`/`.java`/`.md` 的缩进与行尾规则可被编辑器识别（抽查 2 个 IDE 或 `editorconfig-checker` 说明）。
  - [ ] `README.md` 含产品一句话定位、文档索引、红线声明与"快速启动以 DEVELOPMENT.md 为准"的指引。
  - [ ] 首次提交信息符合 `type(scope): subject` 形式（如 `chore(repo): initialize monorepo skeleton`），未提交任何构建产物或敏感文件。
- **测试用例**：
  - `UT-REPO-001` — 目录/文件存在性与基线 §3 一致性检查（脚本或清单比对）。
  - `UT-REPO-002` — `.gitignore` 规则命中检查（`git check-ignore` 覆盖表）。
  - `IT-REPO-001` — 仓库状态检查：工作区干净、跟踪文件清单不含构建产物与 `*.log`/`*.db`。
- **当前状态**：DONE（2026-12-01；证据见 docs/reports/TEST-REPORT-V0.1.md）

---

### TASK-002 工程规范与协作约定（分支模型、提交规范、审查清单、文档索引）

> Sprint 0 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-002
- **任务名称**：工程规范与协作约定（分支模型、提交规范、审查清单、文档索引）
- **需求描述**：把团队协作规则固化为仓库内可查阅的文件：分支模型、提交信息规范、PR 审查清单、文档索引与待办约定；同时提供 `.prettierrc` 与 `eslint.config.js`（ESLint 9 flat config）的初版供 TASK-003 安装依赖后验证。对应 FR-001、DEVELOPMENT.md §10。
- **技术实现**：
  - 分支模型：`main` 受保护（不直接推送）、`feat/TASK-xxx-<slug>`、`fix/TASK-xxx-<slug>`、`chore/TASK-xxx-<slug>`；合并方式与责任人在 `CONTRIBUTING.md` 写明。
  - 提交规范：Conventional Commits（`feat|fix|refactor|test|docs|chore|build|ci(scope): subject`），footer 必须带 `Refs: TASK-0xx`，破坏性变更写 `BREAKING CHANGE:`。
  - PR 模板 `.github/pull_request_template.md`：变更摘要、关联任务、验证方式（命令与结果）、红线自查、截图/录屏（Electron/UI 任务必需）、风险与回滚。
  - 审查清单：与本文 §11.3 对齐（功能/基线一致性/安全/测试/风格/文档），作为 PR 模板勾选项。
  - 文档索引 `docs/README.md`：列出 12 份交付文档、当前状态（并行撰写中/待评审/已评审）与维护人；声明 `_design-baseline.md` 为唯一事实来源。
  - `.prettierrc`（`singleQuote:true`、`semi:false`、`printWidth:100`、`trailingComma:'es5'`，与 DEVELOPMENT.md 约定一致）；`eslint.config.js` 采用 flat config，引入 `typescript-eslint` 与 `eslint-plugin-vue` 的基础配置（依赖在 TASK-003 安装，本任务只落配置）。
- **前置依赖**：TASK-001
- **修改文件**：
  - `CONTRIBUTING.md`（新增）
  - `.github/pull_request_template.md`（新增）
  - `.github/ISSUE_TEMPLATE/task.md`（新增）
  - `docs/README.md`（新增，文档索引）
  - `.prettierrc`（新增）
  - `eslint.config.js`（新增）
  - `README.md`（修改：链接 CONTRIBUTING.md 与 docs/README.md）
- **验收标准**：
  - [ ] 分支模型、提交规范、合并要求、责任人分工在 `CONTRIBUTING.md` 中可执行（给出分支命名示例、提交示例、PR 流程步骤）。
  - [ ] PR 模板包含"关联 TASK 编号、验证命令与结果、红线自查、风险与回滚"四类必填项。
  - [ ] 审查清单条目覆盖 §11.3 全部检查维度，且可在 PR 中逐项勾选。
  - [ ] `docs/README.md` 列出全部 12 份交付文档与状态，明确"基线为唯一事实来源"。
  - [ ] `.prettierrc` 与 `eslint.config.js` 语法有效（Node 解析通过），配置项与 DEVELOPMENT.md §10 不冲突。
  - [ ] 文档内引用的路径与基线 §3 一致（抽查 5 处，无失效链接）。
- **测试用例**：
  - `UT-REPO-003` — 规范文件存在性/必备章节检查（分支/提交/审查/文档索引）。
  - `UT-REPO-004` — 提交信息正则校验：合法样例通过、非法样例（缺 `Refs`、无 scope、大写开头）失败。
- **当前状态**：DONE（2026-12-01；证据见 docs/reports/TEST-REPORT-V0.1.md）

---

### TASK-003 根工作区与依赖锁定（npm workspaces、engines、.nvmrc、lock）

> Sprint 0 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-003
- **任务名称**：根工作区与依赖锁定（npm workspaces、engines、.nvmrc、lock）
- **需求描述**：建立私有根包与 npm workspaces（`apps/*`、`packages/*`），锁定 Node/npm 版本，提供基线 §11 要求的 11 个根脚本（先以明确"未实现"占位，TASK-005/009/012/013 逐步替换为真实命令），生成并提交 `package-lock.json`。对应 FR-001、基线 §2/§3/§11、ADR-001。
- **技术实现**：
  - 根 `package.json`：`"private": true`、`"workspaces": ["apps/*","packages/*"]`、`"version": "0.1.0"`、`engines: { node: ">=24.18.0 <25", npm: ">=11.0.0" }`、`packageManager` 不指定 pnpm；根 devDependencies：`concurrently@10.0.7`、`wait-on@9.5.1`、`cross-env@10.1.0`。
  - 根 scripts（键名与基线 §11 逐字一致）：`check:env`、`dev`、`build`、`build:server`、`build:jre`、`build:installer`、`test`、`test:server`、`test:desktop`、`lint`、`verify`。占位实现必须打印 `TASK-0xx: not implemented` 并以退出码 1 结束，避免"空跑即通过"。
  - `apps/desktop/package.json`：`name: "@interview-copilot/desktop"`、`version: "0.1.0"`、`private: true`、依赖版本按基线 §2.1 精确锁定（含 electron 45.5.0、electron-vite 6.0.0、vite 8.4.0、vue 3.5.46、vue-router 5.5.3、pinia 4.1.0、element-plus 2.14.9、@element-plus/icons-vue 2.3.2、tailwindcss 3.4.19、postcss 8.5.34、autoprefixer 10.7.1、typescript 5.9.3、vue-tsc 3.3.14、markdown-it 15.0.3、highlight.js 11.12.0、dompurify 3.5.0、electron-log 5.4.4、vitest 5.1.2、@vue/test-utils 2.6.0、jsdom 31.0.1、@playwright/test 1.65.1、eslint 9.39.5、typescript-eslint 8.74.0、eslint-plugin-vue 10.12.1、vue-eslint-parser 10.4.2、prettier 3.10.1、@types/node 24.19.4、globals 17.14.0、electron-builder 26.18.0）。
  - `packages/shared/package.json`：`name: "@interview-copilot/shared"`、`version: "0.1.0"`、`main/module/types` 指向 `src/index.ts`（构建方式在 TASK-009 定稿）；`apps/server` 不创建 `package.json`（Maven 工程，不参与 npm workspace 解析）。
  - `.nvmrc` 内容 `24.18.0`；`npm install` 生成 `package-lock.json`（lockfileVersion 3）并提交。
  - 不使用 pnpm（ADR-001）；不安装 `@swc/core`（electron-vite optional peer，V0.1 不装）；不引入任何需要 node-gyp/本地编译的依赖（本机无 VS Build Tools）。
- **前置依赖**：TASK-001
- **修改文件**：
  - `package.json`（新增，根）
  - `package-lock.json`（新增，提交）
  - `.nvmrc`（新增）
  - `apps/desktop/package.json`（新增）
  - `packages/shared/package.json`（新增）
- **验收标准**：
  - [ ] `npm ci` 在干净环境（删除 `node_modules` 后）成功，无 `EBADENGINE`、无 gyp/本地编译输出。
  - [ ] `npm ls --depth=0` 无 `missing`/`invalid`；`package-lock.json` 已提交且与 `package.json` 一致。
  - [ ] 根 `package.json` 的 `workspaces`、`engines`、包名（`@interview-copilot/desktop`、`@interview-copilot/shared`）与基线 §3 一致。
  - [ ] 11 个根脚本键名与基线 §11 完全一致；占位脚本执行时输出明确"未实现"信息且退出码非 0。
  - [ ] 依赖版本与基线 §2.1 逐项一致（脚本比对版本表，无 `^`/`~` 漂移）；未出现 pnpm 相关文件/字段。
  - [ ] `.nvmrc` 为 `24.18.0`，`node -v` 与之一致。
- **测试用例**：
  - `UT-ROOT-001` — 根 `package.json` 字段校验（workspaces/engines/version/包名）。
  - `UT-ROOT-002` — 根脚本键集合与基线 §11 一致；依赖版本与基线 §2.1 一致。
  - `IT-ROOT-001` — 干净环境 `npm ci` + `npm ls --depth=0` 校验。
- **当前状态**：DONE（2026-12-01；证据见 docs/reports/TEST-REPORT-V0.1.md）

---

### TASK-004 环境自检脚本 `scripts/check-env.ps1`

> Sprint 0 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-004
- **任务名称**：环境自检脚本 `scripts/check-env.ps1`
- **需求描述**：提供只读的环境自检脚本，逐项检查基线 §1 要求的工具与资源（Node/npm/JDK 21/Maven Wrapper/Git/磁盘/网络），输出 `[PASS]/[WARN]/[FAIL]` 与汇总，退出码 0（无 FAIL）或 1（有 FAIL）；不得安装依赖、不得修改系统。对应 FR-001、DEVELOPMENT.md §11。
- **技术实现**：
  - 兼容 Windows PowerShell 5.1（基线实测 5.1.26100）：不使用 `pwsh` 独有语法、不使用 `??`/三元等 PS7 语法；`$ErrorActionPreference='Stop'` 配合显式 `try/catch` 记录失败项。
  - 检查项：Node 24.x（`node -v`）、npm ≥11、`JAVA_HOME` 指向 JDK 21 且 `java -version` 可执行、Maven Wrapper（`apps/server/mvnw.cmd`，未就绪时 WARN 并提示 TASK-005）、Git ≥2.5x、C 盘剩余 ≥5 GB、`registry.npmjs.org` 与 `repo.maven.apache.org` 可访问（超时 5 s，失败为 WARN 而非 FAIL，允许离线开发）、pnpm 未安装（INFO，ADR-001 不使用）、VS Build Tools 未安装（WARN，预期缺失，禁止本地编译依赖）。
  - 输出格式：每项一行 `[PASS]/[WARN]/[FAIL] <检查项> — <实际值/修复建议>`；末尾汇总 `X PASS / Y WARN / Z FAIL` 并以退出码表达结论。
  - 通过根脚本 `npm run check:env` 调用；脚本参数允许 `-Json` 输出机器可读结果（便于后续 verify.ps1 复用）。
- **前置依赖**：TASK-001
- **修改文件**：
  - `scripts/check-env.ps1`（新增）
  - `package.json`（修改：`check:env` 脚本指向该文件）
- **验收标准**：
  - [ ] 在基线 §1 实测环境执行输出逐项 PASS/WARN，无 FAIL；汇总数量与逐项一致；退出码 0。
  - [ ] 模拟缺失项（如临时改坏 `JAVA_HOME` 或隐藏 git）时对应项输出 FAIL、汇总正确、退出码 1，并给出可操作修复建议。
  - [ ] 脚本不写任何文件、不安装依赖、不修改系统/环境变量（执行前后 `git status` 无变化）。
  - [ ] 脚本在 Windows PowerShell 5.1 下可直接执行（不依赖 pwsh 7）。
  - [ ] 单次执行 ≤60 s；网络检查有超时上限，不无限等待。
  - [ ] pnpm 未安装与 VS Build Tools 未安装被识别为"预期 WARN/INFO"，而非 FAIL（ADR-001、基线 §1）。
- **测试用例**：
  - `UT-ENV-001` — 全通过场景：断言输出无 FAIL、退出码 0、每项格式合法。
  - `UT-ENV-002` — 缺失项场景：注入失败（mock PATH/环境变量），断言 FAIL 项、汇总与退出码 1。
  - `IT-ENV-001` — 在实机执行并与基线 §1 实测表逐项比对，记录允许的 WARN（pnpm/VS Build Tools）。
- **当前状态**：DONE（2026-12-01；证据见 docs/reports/TEST-REPORT-V0.1.md）

---

### TASK-005 后端 Maven 骨架 + Spring Boot 启动 + `/health`

> Sprint 0 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-005
- **任务名称**：后端 Maven 骨架 + Spring Boot 启动 + `/health`
- **需求描述**：创建 `apps/server` Maven 工程（Spring Boot 3.5.16、Java 21），提交 Maven Wrapper 3.10.0，实现启动类与 `GET /api/v1/health`，配置仅监听 `127.0.0.1`、端口来自 `ICP_PORT`（默认 18765）、虚拟线程开启。对应 FR-004、基线 §2.2/§4/§7.1、ARCHITECTURE.md 构建章节。
- **技术实现**：
  - `pom.xml`：`parent=org.springframework.boot:spring-boot-starter-parent:3.5.16`；`groupId=com.interviewcopilot`、`artifactId=interview-copilot-server`、`version=0.1.0`、`java.version=21`、`maven.compiler.release=21`；依赖：`spring-boot-starter-web`、`spring-boot-starter-validation`、`spring-boot-starter-test`；插件：`spring-boot-maven-plugin`（可执行 jar）、`jacoco-maven-plugin 0.8.16`（report 在 TASK-040 启用阈值）。
  - Maven Wrapper：`mvnw`、`mvnw.cmd`、`.mvn/wrapper/maven-wrapper.properties`（distribution 3.10.0），通过 `mvn -N wrapper:wrapper` 生成并提交。
  - 启动类 `com.interviewcopilot.InterviewCopilotApplication`；`@SpringBootApplication` + `@MapperScan("com.interviewcopilot")` 占位（MyBatis 在 TASK-007 接入）。
  - `application.yml`：`server.address: 127.0.0.1`、`server.port: ${ICP_PORT:18765}`、`server.servlet.context-path: /api/v1`（或统一 `@RequestMapping("/api/v1")`，二选一在任务报告中定稿并保持全仓库一致）、`spring.threads.virtual.enabled: true`、应用名 `interview-copilot-server`、日志文件输出到 `${ICP_LOG_DIR:./logs}/server.log` 的基本配置（细化在 TASK-006）。
  - `health/HealthController`：`GET /health` 返回 `{status:'UP', version:'0.1.0', db:'DOWN'|'UP', startedAt:'<ISO-8601 UTC>'}`；在 TASK-007 前 `db` 允许为 `DOWN` 并在任务报告注明（TASK-007 完成后必须为 `UP`）。
  - 根脚本 `build:server` 在 TASK-012 提供完整封装；本任务先保证 `mvnw -DskipTests package` 可产出 jar。
- **前置依赖**：TASK-003
- **修改文件**：
  - `apps/server/pom.xml`（新增）
  - `apps/server/mvnw`、`apps/server/mvnw.cmd`、`apps/server/.mvn/wrapper/maven-wrapper.properties`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/InterviewCopilotApplication.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/health/HealthController.java`（新增）
  - `apps/server/src/main/resources/application.yml`（新增）
  - `apps/server/src/test/java/com/interviewcopilot/InterviewCopilotApplicationTests.java`（新增）
- **验收标准**：
  - [ ] `cd apps/server && ./mvnw -DskipTests package`（Windows：`mvnw.cmd`）成功，产出 `target/interview-copilot-server-0.1.0.jar`。
  - [ ] 启动 jar 后 `GET http://127.0.0.1:18765/api/v1/health` 返回 200，body 含 `status=UP`、`version=0.1.0`、`startedAt`（ISO-8601 UTC）。
  - [ ] 设置 `ICP_PORT=18766` 启动后服务监听 18766 且 18765 不可达（证明端口来自环境变量）。
  - [ ] 服务不监听 `0.0.0.0`（`netstat -ano | findstr :18765` 仅显示 127.0.0.1；或 `Get-NetTCPConnection` 验证）。
  - [ ] Java 版本为 21、虚拟线程已启用（日志或 `Thread.isVirtual()` 断言）；`mvnw -v` 显示 Maven 3.10.0。
  - [ ] 提交内容不含 `target/`、`logs/`、IDE 配置；README/DEVELOPMENT 中记录的启动命令与实际一致。
- **测试用例**：
  - `UT-SRV-001` — 启动类/配置绑定校验（端口、address、context-path 取值符合基线）。
  - `IT-SRV-001` — `@SpringBootTest` 上下文加载 + MockMvc 请求 `/api/v1/health` 断言 200 与字段。
  - `IT-SRV-002` — 以随机/指定 `ICP_PORT` 启动并断言端口生效、仅 loopback 可连通。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 2」）

---

### TASK-006 后端统一基础设施（ApiResponse/ErrorCode/异常处理/traceId/日志）

> Sprint 0 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-006
- **任务名称**：后端统一基础设施（ApiResponse/ErrorCode/异常处理/traceId/日志）
- **需求描述**：实现统一响应封装、稳定错误码枚举、全局异常处理、`traceId` 贯穿请求与日志、结构化日志与脱敏、`AppProperties` 配置绑定。这是后续所有 Controller 的契约基础，对应 FR-004、基线 §7/§9.7、API.md 统一响应章节。
- **技术实现**：
  - `common/api`：`ApiResponse<T>{success,data,traceId}`、`ApiError{code,message,details}`、`PageResult<T>{items,total,page,size}`；成功/失败静态工厂方法。
  - `common/error`：`ErrorCode` 枚举**逐项**覆盖基线 §7.4（OK、COMMON_INTERNAL_ERROR、COMMON_VALIDATION_FAILED、COMMON_NOT_FOUND、COMMON_CONFLICT、COMMON_DB_BUSY、SECURITY_UNAUTHORIZED、SECURITY_FORBIDDEN、AI_PROVIDER_* 系列、CONFIG_* 系列、DB_MIGRATION_FAILED），每项携带 `httpStatus` 与默认中文文案；`BusinessException(code, message, details)`。
  - `common/error/GlobalExceptionHandler`（`@RestControllerAdvice`）：`BusinessException` → 对应 HTTP；`MethodArgumentNotValidException`/`ConstraintViolationException` → 400 `COMMON_VALIDATION_FAILED` + `details.fields`；未捕获异常 → 500 `COMMON_INTERNAL_ERROR`（不泄漏堆栈与上游报文）；返回体统一 `{success:false,error:{code,message,details},traceId}`。
  - `common/logging/TraceIdFilter`：每请求生成 UUID，写入 MDC 与响应头（是否回写 `X-Trace-Id` 由本任务定稿并在 ARCHITECTURE/DEVELOPMENT 记录）；`common/logging/LogMasker`：对 `sk-...`、`Bearer ...`、`x-api-key` 值等脱敏。
  - `common/config/AppProperties`（`@ConfigurationProperties(prefix="app")`）：集中超时（连接 10 s/首包 30 s/空闲 60 s/总 300 s）、重试次数、上下文消息上限等可调项（键名与基线 §8 参数一致）。
  - `logback-spring.xml`：输出时间/级别/线程/traceId/logger/消息；文件 `server.log` 按大小滚动（策略与保留天数由本任务定稿并在 DEVELOPMENT 记录）；默认不打印请求/响应正文（`privacy.logPromptContent=false` 的落地）。
- **前置依赖**：TASK-005
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/common/api/{ApiResponse,ApiError,PageResult}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/common/error/{ErrorCode,BusinessException,GlobalExceptionHandler}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/common/logging/{TraceIdFilter,LogMasker}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/common/config/AppProperties.java`（新增）
  - `apps/server/src/main/resources/logback-spring.xml`（新增）
  - `apps/server/src/main/resources/application.yml`（修改：日志/结构化配置）
  - 对应测试类（新增，见测试用例）
- **验收标准**：
  - [ ] `ErrorCode` 枚举项与基线 §7.4 表格逐项一致（数量与 code 字符串完全一致，脚本比对），无新增未登记错误码。
  - [ ] 成功响应恒为 `{success:true,data,...,traceId}`；失败响应恒为 `{success:false,error:{code,message,details},traceId}`（MockMvc 验证）。
  - [ ] 参数校验失败返回 400 + `COMMON_VALIDATION_FAILED`，`details.fields` 含字段名与原因。
  - [ ] 未捕获异常返回 500 + `COMMON_INTERNAL_ERROR`，响应中不含异常堆栈、SQL、上游原始报文；日志中记录完整异常与 traceId。
  - [ ] traceId 在同一次请求的响应体、响应头（若采用）与日志行中一致；相邻请求 traceId 不同。
  - [ ] 日志中出现 `sk-`、`Bearer `、`x-api-key` 值时被脱敏（构造样例日志断言）。
  - [ ] `AppProperties` 可通过 `application.yml` 覆盖超时/重试参数，绑定失败时启动报错且信息可读。
- **测试用例**：
  - `UT-COMMON-001` — `ErrorCode` 唯一性与 HTTP 映射（枚举全量遍历；与基线 §7.4 清单比对）。
  - `UT-COMMON-002` — `ApiResponse`/`PageResult` 序列化字段与 JSON 结构。
  - `UT-COMMON-003` — `LogMasker` 对 `sk-`/`Bearer`/`x-api-key` 样例的脱敏结果。
  - `IT-COMMON-001` — MockMvc 校验异常 → 400 + `COMMON_VALIDATION_FAILED` + `details.fields`。
  - `IT-COMMON-002` — 未捕获异常 → 500 统一结构、无堆栈泄漏、日志含 traceId 与异常。
  - `IT-COMMON-003` — traceId 在响应/日志一致性，相邻请求不同。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 3」）

---

### TASK-007 SQLite + Flyway V1/V2 + MyBatis 接入 + 迁移测试

> Sprint 0 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-007
- **任务名称**：SQLite + Flyway V1/V2 + MyBatis 接入 + 迁移测试
- **需求描述**：接入 SQLite（sqlite-jdbc 3.49.1.0，Boot 托管）与 Flyway 11.7.2，落盘 `V1__init_schema.sql`/`V2__seed_providers_and_prompts.sql`（与 DATABASE.md 原文逐字一致），配置 Hikari 单连接、WAL/busy_timeout/foreign_keys，接入 MyBatis 3.0.5 与通用实体/Mapper，`/health` 的 `db` 变为 `UP`。对应 FR-005、FR-006、基线 §6、ADR-004/009/014。
- **技术实现**：
  - `pom.xml` 增加 `spring-boot-starter-jdbc`、`org.xerial:sqlite-jdbc:3.49.1.0`、`org.flywaydb:flyway-core:11.7.2`（均按 Boot 托管，不覆盖版本）、`org.mybatis.spring.boot:mybatis-spring-boot-starter:3.0.5`。
  - 连接串：`jdbc:sqlite:${ICP_DATA_DIR}/data/interview-copilot.db`；首次启动确保 `${ICP_DATA_DIR}/data` 存在（启动前置检查，失败给出可读错误并拒绝启动）。
  - SQLite 参数：Hikari `maximum-pool-size=1`、`connection-init-sql` 执行 `PRAGMA journal_mode=WAL; PRAGMA busy_timeout=5000; PRAGMA synchronous=NORMAL; PRAGMA foreign_keys=ON;`（具体实现方式在任务报告记录，必须四项全部生效）。
  - Flyway：`locations=classpath:db/migration`、`baseline-on-migrate=false`、`validate-on-migrate=true`、`clean-disabled=true`、`out-of-order=false`；迁移文件放 `apps/server/src/main/resources/db/migration/`；迁移失败时应用拒绝启动并记录 `DB_MIGRATION_FAILED`。
  - MyBatis：`@MapperScan` 生效、`map-underscore-to-camel-case=true`、XML 目录 `src/main/resources/mapper/<module>/*.xml`；为 7 张表建立实体与最小 Mapper（Provider/Model/Prompt/Session/Message/Setting/CallLog 的 `selectById`/`list` 等基础方法，完整 CRUD 在 TASK-017/018/026 扩展）。
  - `health` 的 `db` 字段：执行 `SELECT 1` 成功为 `UP`，异常为 `DOWN` 且不抛 500（按 API.md 约定）。
  - 迁移测试基础设施：使用内存 SQLite（`jdbc:sqlite::memory:`）+ Flyway 执行全部迁移，断言表/索引/种子；另测"空库首启→二次启动跳过→坏迁移拒启"。
- **前置依赖**：TASK-006
- **修改文件**：
  - `apps/server/pom.xml`（修改：sqlite/flyway/mybatis 依赖）
  - `apps/server/src/main/resources/application.yml`（修改：数据源/Flyway/MyBatis/日志）
  - `apps/server/src/main/resources/db/migration/V1__init_schema.sql`（新增，DATABASE.md 原文）
  - `apps/server/src/main/resources/db/migration/V2__seed_providers_and_prompts.sql`（新增，DATABASE.md 原文）
  - `apps/server/src/main/java/com/interviewcopilot/provider/entity/{AiProvider,AiModel}.java`、`provider/repository/{ProviderRepository,ModelRepository}.java` 等 7 表实体/Mapper（新增）
  - `apps/server/src/main/resources/mapper/**/*.xml`（新增，按模块分目录）
  - `apps/server/src/main/java/com/interviewcopilot/health/HealthController.java`（修改：db 状态）
- **验收标准**：
  - [ ] 空库启动后 Flyway 执行 V1/V2，`flyway_schema_history` 有两条 `success=1` 记录；7 张表与 4 个索引全部存在（`PRAGMA table_info`/`PRAGMA index_list` 断言）。
  - [ ] 种子数据正确：5 个内置供应商、3 个内置提示词（`QA_DEFAULT`/`MOCK_INTERVIEWER`/`WRITTEN_TEST_TUTOR`）、**12** 个默认设置项（基线 §6.2：`app.theme`、`app.language`、`ai.defaultProviderId`、`ai.defaultModelKey`、`chat.contextMessageLimit`、`chat.autoTitle`、`ui.floating.opacity`、`ui.floating.alwaysOnTop`、`ui.shortcut.toggleFloating`、`ui.shortcut.quickSend`、`privacy.logPromptContent`、`tray.enabled`）。
  - [ ] 二次启动 Flyway 跳过（`validate` 通过、无新版本执行），数据不丢（写入一条会话后重启仍可读）。
  - [ ] 坏迁移场景：故意注入校验失败的迁移后应用拒绝启动，日志/错误码含 `DB_MIGRATION_FAILED`，不产生半初始化库。
  - [ ] SQLite 参数生效：`journal_mode=wal`、`busy_timeout=5000`、`synchronous=1(NORMAL)`、`foreign_keys=1`、Hikari 池大小 1（逐项查询断言）。
  - [ ] 外键级联生效：删除 `chat_session` 行后其 `chat_message` 被级联删除（`ON DELETE CASCADE`）。
  - [ ] `/api/v1/health` 返回 `db=UP`；`SELECT 1` 故障注入时返回 `db=DOWN` 且 HTTP 200（不 500）。
  - [ ] 数据库文件位于 `${ICP_DATA_DIR}/data/interview-copilot.db`，WAL 伴生文件存在。
- **测试用例**：
  - `UT-DB-001` — 迁移脚本命名/版本顺序检查（V1、V2 前缀与递增，无重复版本）。
  - `IT-DB-001` — 空库 → 全量迁移 → 7 表/4 索引/种子计数断言。
  - `IT-DB-002` — 二次启动跳过迁移、数据持久化（会话写入→重启→读取）。
  - `IT-DB-003` — 坏迁移 → 启动失败 + `DB_MIGRATION_FAILED`。
  - `IT-DB-004` — SQLite PRAGMA 与 Hikari 池参数断言。
  - `IT-DB-005` — Mapper CRUD 冒烟 + 外键级联断言。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 4」）

### TASK-008 本地令牌安全过滤器 + CORS

> Sprint 0 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-008
- **任务名称**：本地令牌安全过滤器 + CORS
- **需求描述**：为所有 `/api/**`（`GET /health` 除外）增加 `X-ICP-Token` 鉴权，令牌来自主进程注入的 `ICP_LOCAL_TOKEN`，使用常量时间比较；配置仅允许开发/生产来源的 CORS 策略，拒绝其他 Origin。对应 FR-004、基线 §9.3、API.md §1.4/§1.6。
- **技术实现**：
  - `security/LocalTokenService`：从 `ICP_LOCAL_TOKEN` 读取令牌（启动时缺失即失败并给出明确错误，测试通过属性注入）；校验长度/非空；提供 `matches(String provided)` 使用 `MessageDigest.isEqual` 常量时间比较；令牌不落盘、不写日志、不出现在异常消息。
  - `security/LocalTokenFilter`（`OncePerRequestFilter`）：放行 `GET /health` 与 `OPTIONS` 预检；其余请求读取 `X-ICP-Token`，缺失或不匹配返回 401 `SECURITY_UNAUTHORIZED`（统一响应结构，走 `GlobalExceptionHandler` 风格），不区分"缺失/错误"以防枚举。
  - CORS：允许 `http://localhost:5173`（dev）与 `Origin: null`（生产 `file://`），方法 `GET/POST/PUT/PATCH/DELETE/OPTIONS`，头 `X-ICP-Token, Content-Type`，`allowCredentials=false`；其他 Origin 拒绝（403 `SECURITY_FORBIDDEN` 或按 API.md 约定不返回 CORS 头）。不引入 CSRF token（本地无浏览器 cookie 会话）。
  - 注册方式：`common/config/WebConfig`（`WebMvcConfigurer`）或 `SecurityFilterChain` 二选一，任务报告记录并保证与 CORS 逻辑一致；令牌校验顺序在 traceId 之后、Controller 之前。
- **前置依赖**：TASK-005
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/security/LocalTokenService.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/security/LocalTokenFilter.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/common/config/WebConfig.java`（新增）
  - `apps/server/src/main/resources/application.yml`（修改：CORS/令牌相关配置）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 未携带令牌访问 `/api/v1/settings`（或任一受保护端点）返回 401 + `SECURITY_UNAUTHORIZED` + 统一响应结构。
  - [ ] 携带错误令牌返回 401；携带正确令牌返回 200/业务码（不因鉴权失败给 500）。
  - [ ] `GET /api/v1/health` 无需令牌返回 200；`OPTIONS` 预检不返回 401。
  - [ ] 令牌比较使用 `MessageDigest.isEqual`（静态检查）且令牌值不出现在日志/响应/异常中。
  - [ ] `ICP_LOCAL_TOKEN` 缺失时应用拒绝启动并输出可读错误（不进入"无鉴权可访问"状态）。
  - [ ] CORS：`Origin: http://localhost:5173` 与 `Origin: null` 通过；`Origin: https://evil.example` 被拒绝（预检/实际请求至少一个维度断言）。
  - [ ] 令牌每次启动由主进程轮换的事实不受服务端缓存影响（TASK-011 联调时复数次启动验证）。
- **测试用例**：
  - `UT-SEC-001` — 令牌比较逻辑：正确/错误/空/近似值（恒定时间语义由实现保证）与缺失启动失败。
  - `UT-SEC-002` — Origin 判定：localhost:5173、null、非法 Origin 的允许/拒绝结果。
  - `IT-SEC-001` — MockMvc/真实 HTTP：无令牌/错误令牌 → 401 统一结构；正确令牌 → 通过。
  - `IT-SEC-002` — `/health` 免鉴权与 `OPTIONS` 预检。
  - `IT-SEC-003` — CORS 允许清单与拒绝行为。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 5」）

---

### TASK-009 Electron + Vue3 工程骨架（electron-vite、主窗口、preload 契约）

> Sprint 0 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-009
- **任务名称**：Electron + Vue3 工程骨架（electron-vite、主窗口、preload 契约）
- **需求描述**：搭建 `apps/desktop` 的 Electron 45.5.0 + Vue 3.5.46 + TypeScript 5.9.3 工程（electron-vite 6.0.0 三端构建），实现主进程入口（单实例锁、生命周期、主窗口创建）、`window-state.json` 几何持久化、preload 白名单（基线 §5 全部通道）、CSP 与导航拦截、`packages/shared` 契约包。对应 FR-002、基线 §3/§4/§5/§9.4，ELECTRON.md。
- **技术实现**：
  - `electron.vite.config.ts`：main/preload/renderer 三端配置；renderer 使用 `@vitejs/plugin-vue`；`resolve.alias` 指向 `packages/shared/src`；`@swc/core` 不安装（optional peer）。
  - `electron/main/index.ts`：单实例锁（`app.requestSingleInstanceLock()`，第二实例聚焦已有主窗口）、`app.setPath('userData', …)`（prod `%APPDATA%\InterviewCopilot`，dev `%APPDATA%\InterviewCopilot-dev`）、`whenReady` 后创建主窗口（1280×820、最小 1024×680、`frame:false`、`sandbox:true`、`contextIsolation:true`、`nodeIntegration:false`、`webviewTag:false`）、开发者工具仅 dev 打开；本任务先创建窗口加载占位渲染入口（后端就绪编排在 TASK-011）。
  - `electron/main/windows/main-window.ts` + `main/store/window-state.ts`：读写 `window-state.json`（尺寸/位置/最大化），节流写盘，文件损坏/越界时回退默认值；多显示器越界校正。
  - `electron/main/security/csp.ts`：生产通过 `session.defaultSession.webRequest.onHeadersReceived` 注入基线 §9.5 的 CSP（dev 放宽 `connect-src` 以支持 Vite HMR，不引入远程脚本）；`security/navigation.ts`：`setWindowOpenHandler` 一律 deny、外链 `shell.openExternal`（仅 http/https）、拦截 `will-navigate` 到非应用 origin。
  - `electron/preload/index.ts`：`contextBridge.exposeInMainWorld('icp', …)`，**只**暴露基线 §5 表列出的方法/事件，通道名与 `packages/shared/src/ipc.ts` 常量一一对应；未实现的 handler 返回明确 `{ok:false, code:'NOT_IMPLEMENTED'}` 而不是抛未捕获异常。
  - `packages/shared/src/{ipc.ts,api.ts,constants.ts,index.ts}`：IPC 通道常量与类型、API DTO/SSE 事件类型、默认常量（窗口尺寸、端口基线 18765/回退 10、健康检查 250 ms/45 s、快捷键默认值、透明度 0.92 等，数值与基线逐字一致）。
  - `electron/main/ipc/{index,app,window}.ts`：本任务实现 `app:get-info`、`window:minimize/maximize/close/is-maximized`、`window:open-main`，其余通道在后续任务补齐。
  - 同步锁定 `unplugin-vue-components`、`unplugin-auto-import`、`@types/markdown-it` 版本并写入 `apps/desktop/package.json`（基线 §2.1 注）。
- **前置依赖**：TASK-003
- **修改文件**：
  - `apps/desktop/electron.vite.config.ts`（新增）
  - `apps/desktop/tsconfig.json`、`tsconfig.node.json`、`tsconfig.web.json`（新增）
  - `apps/desktop/electron/main/index.ts`（新增）
  - `apps/desktop/electron/main/windows/main-window.ts`（新增）
  - `apps/desktop/electron/main/store/window-state.ts`（新增）
  - `apps/desktop/electron/main/security/{csp,navigation}.ts`（新增）
  - `apps/desktop/electron/main/ipc/{index,app,window}.ts`（新增）
  - `apps/desktop/electron/preload/index.ts`（新增）
  - `apps/desktop/src/main.ts`、`apps/desktop/src/App.vue`（新增，最小占位入口，TASK-010 替换）
  - `packages/shared/src/{ipc,api,constants,index}.ts`（新增）
  - `apps/desktop/package.json`（修改：脚本与依赖补充）
- **验收标准**：
  - [ ] `npm run dev -w @interview-copilot/desktop`（或 electron-vite dev）启动后主窗口出现，初始 1280×820、最小 1024×680、无系统边框（frameless）。
  - [ ] 连续启动两次只存在一个实例，第二次启动聚焦已有主窗口且新进程退出。
  - [ ] 调整窗口尺寸/位置/最大化后退出并重启，几何信息从 `window-state.json` 正确恢复；删除/损坏该文件后以默认几何启动且不崩溃。
  - [ ] preload 暴露的方法集合与基线 §5 通道表**完全一致**（无多暴露、无缺失；脚本比对 `packages/shared/src/ipc.ts` 常量与 `window.icp` 键）。
  - [ ] 主窗口 `webPreferences` 加固项全部生效（`contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、`webviewTag:false`、`webSecurity:true`），`remote` 模块不可用。
  - [ ] 生产构建产物注入基线 §9.5 CSP；不存在远程脚本/远程页面加载；`window.open` 被 deny、`will-navigate` 到非应用 origin 被拦截。
  - [ ] `packages/shared` 常量与基线数值一致（端口 18765、回退 10、健康检查 250 ms/45 s、默认快捷键、默认透明度 0.92）。
  - [ ] `npm run lint` 与 `vue-tsc --noEmit` 0 error；`electron-vite build` 三端构建成功。
- **测试用例**：
  - `UT-ELEC-001` — IPC 通道常量集合与 preload 暴露面一致性（无额外暴露）。
  - `UT-ELEC-002` — `packages/shared` 常量与基线 §4/§5/§6.2 数值一致性。
  - `IT-ELEC-001` — `window-state.json` 读写往返、损坏 JSON/越界几何回退默认且不崩溃。
  - `E2E-APP-001` — 启动显示主窗口 + 单实例聚焦（TASK-042 前手工执行，其后自动化）。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 6」）

---

### TASK-010 前端基础（Element Plus + Tailwind + 路由 + 布局 + 主题）

> Sprint 0 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-010
- **任务名称**：前端基础（Element Plus + Tailwind + 路由 + 布局 + 主题）
- **需求描述**：搭建渲染进程基础：Vue 3 `<script setup>` + TS + Pinia + vue-router（hash）+ Element Plus（按需自动导入）+ Tailwind 3.4（`preflight:false`），实现 `MainLayout`/`FloatingLayout`、六个路由页面占位、统一主题 tokens 与基础空态/加载态容器。对应 FR-003、基线 §5/§10，ELECTRON.md 前端章节。
- **技术实现**：
  - `src/main.ts`：创建 app、Pinia、router、全局样式；`App.vue` 渲染 `router-view`（按路由 meta 选择布局）。
  - `src/router/index.ts`：`createWebHashHistory`；路由 `/`、`/history`、`/providers`、`/settings`、`/about`、`/floating`；`/:pathMatch(.*)*` 重定向 `/`；`meta.layout` 区分 Main/Floating。
  - `src/layouts/MainLayout.vue`：左侧导航（问答/历史/供应商/设置/关于）+ 内容区 + 标题栏占位（自绘标题栏在 TASK-052 打磨）；`FloatingLayout.vue`：紧凑布局，无主导航。
  - `src/views/{ChatView,HistoryView,ProvidersView,SettingsView,AboutView,FloatingView}.vue`：占位页（标题 + 空态容器），由后续 Sprint 填充。
  - `src/stores/{session,provider,settings,ui}.ts`：Pinia store 骨架（state/actions 签名与 API 契约对齐，占位实现）。
  - `tailwind.config.ts`：`preflight:false`、`content` 覆盖 `src/**/*.{vue,ts}`、主题色 tokens（主色/背景/文字/边框/危险色）；`src/styles/tailwind.css`：`@tailwind base/components/utilities` + 自写 reset（Element Plus 与 Tailwind 共存不冲突）；`src/styles/element-theme.css`：Element Plus 变量覆盖。
  - Element Plus 按需导入：`unplugin-vue-components` + `unplugin-auto-import`（版本在 TASK-009 锁定），`components.d.ts`/`auto-imports.d.ts` 是否提交按任务报告约定并保持 lint/tsc 通过。
  - 主题：默认跟随系统（`app.theme=system`），通过根节点 `data-theme` + CSS 变量实现 light/dark，三态切换能力留出接口（完整切换与持久化在 TASK-048）。
  - `vitest.config.ts`（jsdom 环境）与基础测试示例。
- **前置依赖**：TASK-009
- **修改文件**：
  - `apps/desktop/src/main.ts`、`src/App.vue`（修改：替换 TASK-009 占位入口）
  - `apps/desktop/src/router/index.ts`（新增）
  - `apps/desktop/src/layouts/{MainLayout,FloatingLayout}.vue`（新增）
  - `apps/desktop/src/views/{ChatView,HistoryView,ProvidersView,SettingsView,AboutView,FloatingView}.vue`（新增）
  - `apps/desktop/src/stores/{session,provider,settings,ui}.ts`（新增）
  - `apps/desktop/src/styles/{tailwind.css,element-theme.css}`（新增）
  - `apps/desktop/tailwind.config.ts`、`postcss.config.cjs`、`vitest.config.ts`（新增）
  - `apps/desktop/electron.vite.config.ts`（修改：renderer 插件/别名/自动导入）
- **验收标准**：
  - [ ] 六个路由 `/`、`/history`、`/providers`、`/settings`、`/about`、`/floating` 均可通过 hash 访问并渲染对应布局；主导航高亮与当前路由一致。
  - [ ] 非法 hash 路由（如 `#/not-exist`）重定向到 `/`，不出现空白页。
  - [ ] `tailwind.config.ts` 中 `corePlugins.preflight=false` 生效；Element Plus 按钮/表单样式无错位，自写 reset 生效（视觉抽查 + 样式快照）。
  - [ ] 主题 tokens 统一（颜色/间距/圆角来自 CSS 变量，无散落的魔法色值；抽查 10 处组件）。
  - [ ] 生产构建产物中无远程 URL/远程脚本引用（静态检索 `http(s)://` 仅允许 `127.0.0.1` 与文档链接）。
  - [ ] `npm run lint`、`vue-tsc --noEmit`、`electron-vite build` 全部 0 error。
  - [ ] 路由/主题基础单测通过；`npm run test -w @interview-copilot/desktop` 可执行。
- **测试用例**：
  - `UT-UI-001` — 路由表完整性、非法路由重定向、布局映射。
  - `UT-UI-002` — Tailwind `preflight=false` 配置与主题 tokens 存在性。
  - `E2E-UI-001` — 六路由可达与导航高亮（TASK-042 前手工，其后自动化）。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 9」）

---

### TASK-011 Electron 托管 Java 服务（端口/令牌/启动/健康检查/优雅退出/崩溃恢复）

> Sprint 0 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-011
- **任务名称**：Electron 托管 Java 服务（端口/令牌/启动/健康检查/优雅退出/崩溃恢复）
- **需求描述**：实现主进程对 Java 后端的完整托管：端口选择（18765，占用则 18766–18774）、32 字节令牌生成与注入、spawn `java.exe -jar app.jar`、健康检查轮询（250 ms/45 s）、READY 后创建主窗口、退出时优雅关闭（`/admin/shutdown` → 等待 ≤5 s → `taskkill /T /F`）、崩溃恢复（≤3 次，2/5/10 s 指数退避）、日志落盘；后端实现 `POST /api/v1/admin/shutdown`。对应 FR-007、基线 §4、ELECTRON.md 启动/退出时序。
- **技术实现**：
  - `electron/main/backend/port-picker.ts`：默认 18765；占用时依次尝试 18766–18774（共 10 次尝试）；用 `net` 绑定探测（仅 127.0.0.1）判断可用；全部不可用 → 启动失败并提示端口范围被占用（含排查建议）。
  - `electron/main/backend/token.ts`：`crypto.randomBytes(32).toString('hex')`（64 hex 字符），每次启动重新生成，不落盘。
  - `electron/main/backend/java-process.ts`：生产使用 `process.resourcesPath/runtime/bin/java.exe` 与 `process.resourcesPath/server/app.jar`；开发使用 `JAVA_HOME/bin/java.exe`（或 `ICP_JAVA_BIN` 覆盖）与 `apps/server/target/interview-copilot-server-0.1.0.jar`；注入 `ICP_DATA_DIR`、`ICP_PORT`、`ICP_LOCAL_TOKEN`、`ICP_LOG_DIR`、`ICP_ENV=prod|dev`；stdout/stderr 写入 `logs/server.log`；子进程退出事件上报状态。
  - `electron/main/backend/health.ts`：`GET http://127.0.0.1:<port>/api/v1/health`，间隔 250 ms、总超时 45 s；READY 条件为 HTTP 200 且 `status=UP`（`db` 状态在 TASK-007 后须为 `UP`，本任务先接受 `DOWN` 但记录）；超时/失败给出中文错误 + 打开日志目录入口。
  - `electron/main/backend/backend-client.ts`：向渲染进程提供 `{apiBase, token, status}`；`icp:backend:get-endpoint` 与 `icp:event:backend-status` 事件（`STARTING/READY/FAILED/STOPPED`）按基线 §5 实现。
  - `electron/main/index.ts`：启动顺序 = 单实例锁 → 数据目录（`ICP_DATA_DIR` 即 userData）→ 端口 → 令牌 → spawn → 健康轮询 → 创建主窗口（期间显示本地启动画面，不加载远程内容）→ 注册快捷键（TASK-045 接入）→ 托盘（TASK-047 接入）。
  - 退出顺序：`before-quit` 拦截 → `POST /api/v1/admin/shutdown`（带令牌）→ 等待子进程退出 ≤5 s → 超时 `taskkill /PID <pid> /T /F` → 清理状态；防止重复退出。
  - 崩溃恢复：监听子进程 `exit`（非主动退出且非销毁中）→ 状态 `FAILED` → 自动重启最多 3 次（2 s/5 s/10 s 退避）→ 仍失败弹窗提示并提供"打开日志目录"，启动失败日志必须落盘。
  - 后端：`admin/ShutdownController`（`POST /api/v1/admin/shutdown`，带令牌，幂等，返回 `{ok:true}` 后异步关闭上下文）；`spring.lifecycle.timeout-per-shutdown-phase` 与 Hikari/日志关闭由 ShutdownHook 完成。
  - 根脚本 `dev`：先构建 jar（`mvnw -DskipTests package`），再 `electron-vite dev`；与生产同一 spawn 代码路径，仅替换 java 路径/jar 位置（基线 §4 开发模式）。
- **前置依赖**：TASK-005、TASK-008、TASK-009
- **修改文件**：
  - `apps/desktop/electron/main/backend/{java-process,port-picker,token,health,backend-client}.ts`（新增）
  - `apps/desktop/electron/main/index.ts`（修改：启动/退出/崩溃恢复编排）
  - `apps/desktop/electron/main/ipc/{backend,index}.ts`（新增/修改）
  - `apps/desktop/electron/main/windows/main-window.ts`（修改：READY 后展示）
  - `packages/shared/src/ipc.ts`（修改：backend 通道与状态类型）
  - `apps/server/src/main/java/com/interviewcopilot/admin/ShutdownController.java`（新增）
  - `package.json`（修改：`dev` 脚本真实命令）
- **验收标准**：
  - [ ] `npm run dev` 完整链路：构建 jar → spawn Java → 健康检查 READY → 主窗口展示并加载 `/`；DevTools 无远程页面加载。
  - [ ] 端口被占用时自动回退到 18766–18774，实际端口与 `ICP_PORT` 注入值一致；10 个端口均占用时启动失败并给中文提示。
  - [ ] 令牌为 64 位十六进制（32 字节），每次启动不同；渲染进程经 `icp:backend:get-endpoint` 取得的令牌可访问受保护端点。
  - [ ] 正常退出后无残留 `java.exe`/`electron.exe`；重复退出不产生错误弹窗；端口被释放。
  - [ ] 健康检查失败（如 jar 缺失/Java 路径错误）时 45 s 内失败，展示中文错误与"打开日志目录"，`logs/main.log`/`logs/server.log` 均落盘。
  - [ ] 运行中杀掉 Java 进程 → 状态 `FAILED` → 按 2/5/10 s 自动重启 ≤3 次；重启成功后状态回到 `READY`，连续失败 3 次后提示。
  - [ ] `POST /api/v1/admin/shutdown` 带令牌返回 200 并触发优雅关闭；无令牌 401；重复调用幂等。
- **测试用例**：
  - `UT-HOST-001` — 端口选择序列：18765 可用直接用；被占用→18766…18774；全部占用→失败。
  - `UT-HOST-002` — 令牌生成（32 字节/64 hex、每次不同、不落盘）。
  - `IT-HOST-001` — 健康检查轮询：就绪/超时/非 200 三种分支与最终状态。
  - `IT-HOST-002` — 后端 `/admin/shutdown` 鉴权、幂等与上下文关闭。
  - `E2E-HOST-001` — 启动→READY→退出无残留进程（TASK-042 前手工）。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 7」）

---

### TASK-012 打包骨架（jar/JRE 构建脚本、electron-builder 配置、首次安装包）

> Sprint 0 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-012
- **任务名称**：打包骨架（jar/JRE 构建脚本、electron-builder 配置、首次安装包）
- **需求描述**：实现 `build-server.ps1`、`build-jre.ps1`、`build-installer.ps1` 与 electron-builder 26.18.0 配置，打通"jar + jlink JRE + NSIS 安装包"链路，产出首个可用安装包；jlink 失败时回退完整 JRE 并记录。对应 FR-018、基线 §11、ADR-010/011、DEPLOYMENT.md。
- **技术实现**：
  - `scripts/build-server.ps1`：`apps/server/mvnw.cmd -DskipTests package`；校验产物 `apps/server/target/interview-copilot-server-0.1.0.jar` 存在；复制到 `build/server/app.jar`。
  - `scripts/build-jre.ps1`：从 `JAVA_HOME` 的 jmods 执行 `jlink`，输出 `build/jre`，模块固定为 `java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss`，参数 `--strip-debug --no-header-files --no-man-pages --compress=2`；构建后用 `build/jre/bin/java.exe -jar build/server/app.jar` 启动并断言 `/api/v1/health` 200；失败则回退复制完整 JRE 到 `build/jre` 并打印/记录回退原因与体积差异（不得静默替换）。
  - `scripts/build-installer.ps1`：串行执行 build-server → build-jre → electron-vite build → electron-builder；校验安装包命名 `InterviewCopilot-0.1.0-x64-setup.exe`。
  - `apps/desktop/electron-builder.yml`：`appId=com.interviewcopilot.desktop`、`productName=Interview Copilot`、`artifactName=InterviewCopilot-${version}-${arch}-setup.${ext}`、`directories.output` 指向仓库根 `dist`、`files` 仅 `out/**`、`asar:true`、`extraResources` 映射 `build/server/app.jar → server/app.jar` 与 `build/jre → runtime/**`、`win.target=nsis`、`nsis.oneClick=false`、`perMachine=false`、`allowToChangeInstallationDirectory=true`、`createDesktopShortcut=true`、`createStartMenuShortcut=true`、`deleteAppDataOnUninstall=false`；不配置签名（ADR-011）；winCodeSign 符号链接问题按基线 §11 处理（优先启用开发者模式；备选 `signAndEditExecutable=false`）。
  - 根脚本 `build`、`build:server`、`build:jre`、`build:installer` 替换 TASK-003 占位为真实命令；版本号三处一致（根/`apps/desktop`/`apps/server` 均为 `0.1.0`）。
- **前置依赖**：TASK-011
- **修改文件**：
  - `scripts/build-server.ps1`、`scripts/build-jre.ps1`、`scripts/build-installer.ps1`（新增）
  - `apps/desktop/electron-builder.yml`（新增）
  - `apps/desktop/package.json`（修改：构建脚本/main 字段）
  - `package.json`（修改：build 系列脚本）
  - `.gitignore`（修改：`build/`、`dist/` 已忽略确认）
- **验收标准**：
  - [ ] `npm run build:server` 产出 `apps/server/target/interview-copilot-server-0.1.0.jar` 并复制到 `build/server/app.jar`。
  - [ ] `npm run build:jre` 产出 `build/jre/bin/java.exe`；用该 java 启动 jar 后 `/api/v1/health` 200（脚本断言并输出结果）；若回退完整 JRE，任务报告记录原因、体积与"未验证 jlink 模块完整性"的风险。
  - [ ] `npm run build:installer` 产出 `dist/InterviewCopilot-0.1.0-x64-setup.exe`，命名符合 `InterviewCopilot-${version}-${arch}-setup.${ext}`。
  - [ ] 安装包安装后桌面 + 开始菜单快捷方式存在，可自定义安装目录，普通用户可安装（无需管理员）。
  - [ ] 安装后的应用可启动并显示主窗口（后端就绪链路复用 TASK-011）。
  - [ ] `electron-builder.yml` 关键字段与基线 §11 逐项一致（appId/productName/artifactName/perMachine/files/extraResources/asar/deleteAppDataOnUninstall）。
  - [ ] 版本号 `0.1.0` 在三处一致（脚本校验）；安装包内不含源码、测试 Key、证书、`.env`、`node_modules` 源码目录。
  - [ ] 安装包未签名的事实与 SmartScreen 提示写入任务报告，TASK-058 复核。
- **测试用例**：
  - `UT-BUILD-001` — 版本号三处一致、artifactName 模板、`electron-builder.yml` 关键字段断言。
  - `IT-BUILD-001` — jlink 产物启动 jar + `/api/v1/health` 200（或回退完整 JRE 的可复现记录）。
  - `E2E-PKG-001` — 构建安装包 → 安装 → 启动显示主窗口（首次安装包冒烟）。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 8」）

---

### TASK-013 冒烟脚本 `scripts/smoke.ps1` 与 `scripts/verify.ps1`

> Sprint 0 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-013
- **任务名称**：冒烟脚本 `scripts/smoke.ps1` 与 `scripts/verify.ps1`
- **需求描述**：提供本地质量门禁 `verify.ps1`（lint → 后端测试 → 前端测试 → 构建校验，失败即停并非 0 退出）与安装后冒烟脚本 `smoke.ps1`（启动→健康→迁移→退出→无残留，输出 PASS/FAIL 汇总）。对应 FR-001/FR-018、基线 §11、DEVELOPMENT.md §4。
- **技术实现**：
  - `scripts/verify.ps1`：步骤 1 `npm run lint`；步骤 2 `npm run test:server`；步骤 3 `npm run test:desktop`；步骤 4 `npm run build:server`；步骤 5 `electron-vite build`（desktop）；每步输出 `[PASS]/[FAIL] <步骤>` 与耗时；任一步失败立即停止并汇总，退出码 1；支持 `-SkipTests`/`-Only <step>` 等参数（按需，最小实现）。
  - `scripts/smoke.ps1`：参数 `-ExePath`（已安装应用路径，默认从注册表/常见路径探测）与 `-DataDir`；执行：检查应用可执行文件存在 → 启动进程 → 轮询 `/api/v1/health`（250 ms/45 s）→ 校验 `status=UP`、`db=UP` → 校验数据目录下 `data/interview-copilot.db` 存在且 7 张表可读（可用 sqlite CLI 或后端 health/迁移标记）→ 退出应用 → 等待进程消失 ≤10 s → 检查无残留 `java.exe`/`Interview Copilot.exe`；输出逐项结果与汇总；退出码表达结论。
  - 两脚本均兼容 Windows PowerShell 5.1；不修改系统、不写注册表（只读探测允许）；日志与结果输出到控制台，可选写入 `test-results/`（gitignore）。
  - 根脚本 `verify`、`test`、`test:server`、`test:desktop` 替换 TASK-003 占位（前端测试真实命令依赖 TASK-040 的测试脚本，本任务先接线并在 TASK-040 复核）。
- **前置依赖**：TASK-011
- **修改文件**：
  - `scripts/verify.ps1`（新增）
  - `scripts/smoke.ps1`（新增）
  - `package.json`（修改：`verify`/`test` 等脚本接线）
  - `.gitignore`（修改：`test-results/`）
- **验收标准**：
  - [ ] `npm run verify` 在干净工作树按顺序执行 5 个步骤，全部通过时退出码 0 并输出汇总；任一步失败时立即停止、退出码 1 且失败原因可读。
  - [ ] 人为制造 lint 失败/测试失败时 `verify.ps1` 正确短路（不继续执行后续步骤）。
  - [ ] `scripts/smoke.ps1 -ExePath <已安装应用>` 完成启动→health→DB→退出链路并输出逐项 PASS；安装包首次安装后可执行。
  - [ ] 冒烟退出后 10 s 内无残留 `java.exe`/应用进程；超时判定失败并输出残留 PID。
  - [ ] 两脚本在 Windows PowerShell 5.1 下可执行；重复执行结果一致（幂等、无副作用）。
  - [ ] 脚本失败信息包含"下一步怎么做"（如先 `npm ci`、先构建 jar、检查日志目录）。
- **测试用例**：
  - `UT-SMOKE-001` — `verify.ps1` 失败短路与退出码（注入失败步骤）。
  - `IT-SMOKE-001` — `verify.ps1` 全链路通过记录（本地实测环境）。
  - `E2E-SMOKE-001` — `smoke.ps1` 对已安装应用执行全链路冒烟并留证。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 10」）

---

### TASK-014 Sprint 0 验收（安装→启动→健康→迁移→退出全链路）

> Sprint 0 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-014
- **任务名称**：Sprint 0 验收（安装→启动→健康→迁移→退出全链路）
- **需求描述**：在接近干净的环境执行 Sprint 0 全部出口标准，形成验收证据（命令输出、日志片段、截图/录屏、安装包校验和），确认 M0"可安装骨架"达成；不通过项登记为阻断并保持 `IN_PROGRESS`，不得以"基本可用"通过。对应 FR-001–FR-007、FR-018、基线 §11 冒烟清单。
- **技术实现**：
  - 清理环境：删除 `node_modules`、`build/`、`dist/`、`out/`、`target/`、已安装应用与 `%APPDATA%\InterviewCopilot`（备份用户数据后）。
  - 执行链路：`npm ci` → `npm run check:env`（0 FAIL）→ `npm run verify`（若测试已接线）→ `npm run build:server` → `npm run build:jre` → `npm run build:installer` → 安装 → 启动 → 校验 health/DB → `npm run verify`/`smoke.ps1` → 退出 → 检查残留 → 记录。
  - 验收记录结构：步骤 / 命令 / 预期 / 实际 / 证据路径 / 结论；失败项附最小复现与日志路径。
  - 收尾：更新 §10 状态总表中 TASK-001–013 的状态（仅在证据齐全后）；未通过项的阻断说明写入任务报告与 §12 风险登记。
- **前置依赖**：TASK-001、TASK-002、TASK-003、TASK-004、TASK-005、TASK-006、TASK-007、TASK-008、TASK-009、TASK-010、TASK-011、TASK-012、TASK-013（Sprint 0 全部任务）
- **修改文件**：
  - 本文件 `docs/TASK-PLAN.md`（修改：§10 状态总表 TASK-001–014 状态）
  - 不新增其他文件；验收证据（截图/日志/校验和）作为任务报告附件，不提交二进制大文件到仓库（日志片段可摘录到任务报告）
- **验收标准**：
  - [ ] 从删除构建产物与已安装应用的干净状态出发，按顺序执行构建链路，全部步骤成功（命令、退出码、产物校验和记录在案）。
  - [ ] 安装包可安装（普通用户、可改目录、快捷方式存在），安装后启动显示主窗口。
  - [ ] `/api/v1/health` 返回 200，`status=UP` 且 `db=UP`；SQLite 迁移成功（7 表 + 4 索引 + 种子数据）。
  - [ ] 退出后无残留进程、端口释放；日志文件 `logs/main.log`、`logs/server.log` 落盘且内容可读。
  - [ ] `scripts/verify.ps1` 与 `scripts/smoke.ps1` 均可执行并以退出码表达结果。
  - [ ] 所有不通过项已登记为阻断（含原因/负责人/预计解除时间），Sprint 0 不得在存在阻断时宣布通过。
  - [ ] 验收记录（含证据路径）附在任务报告；`docs/TASK-PLAN.md` §10 状态同步（仅在对应任务确实完成后）。
- **测试用例**：
  - `E2E-ACCEPT-001` — 安装→启动→健康→迁移→退出全链路（Sprint 0 验收）。
  - `E2E-ACCEPT-002` — 退出无残留进程 + 二次启动单实例聚焦。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 11」）

---

## 6. Sprint 1 任务详表（TASK-015–TASK-028）

**Sprint 目标（基线 §12，逐字）**：凭据管理、供应商与模型 CRUD、AI 适配器 + 测试桩、SSE 服务端、设置/提示词。

**Sprint 1 出口标准**：

1. 凭据写入/读取/删除/降级链路通过 Windows 实机集成测试，DB 与日志中无明文 Key（`rg` 证据）。
2. `GET/POST/PUT/DELETE /api/v1/providers`、`/providers/{id}/models`、`/models/**`、`POST /providers/{id}/test`、`POST /providers/{id}/models/sync` 契约与 API.md 一致。
3. 三种协议适配器在 `HttpServer` 桩上完成流式归一化测试（OPENAI_COMPATIBLE/ANTHROPIC/GEMINI）。
4. `POST /api/v1/chat/completions` 通过 SSE 输出 start/delta/reasoning/usage/done/error 六类事件，消息与 `ai_call_log` 落库；取消与错误路径通过。
5. `GET /settings`、`PUT /settings`、`GET /prompts` 可用；上下文装配与 Token 估算符合基线 §8。

**内部实现顺序（依赖链）**：TASK-015 → TASK-016 → TASK-017 → TASK-018 → TASK-019（与 015 并行准备）→ TASK-020/021/022（可并行）→ TASK-023 → TASK-024 → TASK-025 → TASK-026 → TASK-027 → TASK-028。

> 设计补充：Sprint 1 的验收不以"UI 可见"为条件（供应商/模型/设置 UI 在 Sprint 2/3 完成），全部验收通过 curl/集成测试完成；真实 Key 仅用于 TASK-023 的连通性手工验证，且不得入库。

---

### TASK-015 凭据服务与 Windows Credential Manager 接入（JNA）

> Sprint 1 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-015
- **任务名称**：凭据服务与 Windows Credential Manager 接入（JNA）
- **需求描述**：实现 `CredentialService` 抽象与 Windows Credential Manager 实现：按供应商 code 保存/读取/删除 API Key，target 与用户名固定，成功写 DB 的 `credential_ref='wincred'` 与 `key_hint`（末 4 位）；Key 明文仅存在于 Java 内存，不落盘、不入日志。对应 FR-010、基线 §9.1/§9.2、ADR-006、SECURITY.md §6.2。
- **技术实现**：
  - `security/credential/CredentialService` 接口：`save(providerCode, apiKey)`、`load(providerCode)`、`exists(providerCode)`、`delete(providerCode)`、`backend()`；错误码映射：写失败 `CONFIG_CREDENTIAL_WRITE_FAILED`、删除失败 `CONFIG_CREDENTIAL_DELETE_FAILED`、读取缺失/不可用 `CONFIG_KEY_UNAVAILABLE`。
  - `security/credential/WindowsCredentialManager`：JNA 5.19.1 `Advapi32Util.credRead/credWrite/credDelete`；`CRED_TYPE_GENERIC`、`Persist.LOCAL_MACHINE`、target `InterviewCopilot:ai-provider:<providerCode>`、username `interview-copilot`；写入前校验 target 前缀；`credentialBlob` 用后清零引用；删除时 `ERROR_NOT_FOUND` 视为幂等成功；按 providerCode 进程内分锁，避免"删除与写回交错导致凭据复活"。
  - `security/credential/MaskUtil`：`keyHint` 生成规则（末 4 位；长度不足时按 SECURITY.md §5.5 规则处理）、日志/错误消息脱敏工具复用 TASK-006 的 `LogMasker`。
  - 平台判定：仅 Windows 实现；非 Windows 直接返回不可用（V0.1 仅 Windows，不引入 macOS/Linux 分支）。
  - 与 Provider 服务的边界：本任务只提供凭据原子能力，DB 事务内更新 `credential_ref/key_hint` 由 TASK-017 调用本服务完成；写 DB 失败时尽力 `credDelete` 回滚（TASK-017 实现）。
- **前置依赖**：TASK-007
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/security/credential/{CredentialService,WindowsCredentialManager,MaskUtil}.java`（新增）
  - `apps/server/pom.xml`（修改：`jna`、`jna-platform` 5.19.1）
  - `apps/server/src/main/resources/application.yml`（修改：凭据后端相关开关，若无则不加）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 在 Windows 实测环境对测试 code（如 `test-provider`）执行 save → load → delete：load 返回与输入一致的 Key；delete 后 exists=false（目标凭据在"Windows 凭据管理器"中可人工核对）。
  - [ ] target 恰为 `InterviewCopilot:ai-provider:<providerCode>`、username 为 `interview-copilot`、类型为"通用凭据"、持久化为本地计算机（人工核对 + 断言）。
  - [ ] 读取不存在凭据返回 `CONFIG_KEY_UNAVAILABLE`；删除不存在凭据幂等成功（不报错）。
  - [ ] 写失败场景（如模拟 target 非法）返回 `CONFIG_CREDENTIAL_WRITE_FAILED`，且不产生半写入状态。
  - [ ] Key 明文不出现在：日志（`main.log`/`server.log`）、异常 message、DB、接口响应（`rg` 检索证据）。
  - [ ] `MaskUtil` 生成的 `keyHint` 仅为末 4 位；短 Key/异常输入有确定行为并有单测。
  - [ ] 并发保存同一 code 的 2 个请求串行执行（分锁生效），最终凭据为最后一次写入值。
  - [ ] 无需 VS Build Tools 即可编译运行（JNA 自带 win32 原生库）；`mvnw -DskipTests package` 通过。
- **测试用例**：
  - `UT-CRED-001` — target 构造与前缀校验、`MaskUtil` 末 4 位/keyHint 规则与脱敏。
  - `UT-CRED-002` — 同 code 并发写/删的串行语义与幂等删除语义（mock 底层）。
  - `IT-CRED-001` — Windows 实机 CredMan save→load→delete 往返。
  - `IT-CRED-002` — 读取不存在 → `CONFIG_KEY_UNAVAILABLE`；删除不存在 → 幂等成功。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 12」）

---

### TASK-016 凭据 DPAPI 降级、启动自检与掩码/脱敏

> Sprint 1 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-016
- **任务名称**：凭据 DPAPI 降级、启动自检与掩码/脱敏
- **需求描述**：实现 CredMan 不可用时的 DPAPI 降级方案：启动探测凭据后端可用性（不阻塞启动）、经用户确认后以 `CryptProtectData` 用户级加密写 `secrets/<providerCode>.bin`、`credential_ref='dpapi'`；支持恢复后迁移回 CredMan；降级状态可被 UI 读取展示。对应 FR-010、基线 §9.2、SECURITY.md §6.6/§6.7。
- **技术实现**：
  - `security/credential/DpapiFallback`：`CryptProtectData`/`CryptUnprotectData`（JNA `Crypt32`），文件路径 `<ICP_DATA_DIR>/secrets/<providerCode>.bin`（生产即 `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`）；文件内容为 DPAPI blob + 1 字节格式版本头（便于未来迁移）；blob 损坏/跨用户解密失败 → `CONFIG_KEY_UNAVAILABLE` 并提示重新填写。
  - 启动自检：探测 CredMan 可用性（读取本产品一个探针 target 或调用 `credRead` 判断错误码），结果缓存在进程内 `CredentialBackendState`（`wincred|dpapi|unavailable`）；不可用时不阻塞启动，日志 WARN，`/health` 仍 UP。
  - 降级策略（SECURITY.md §6.6）：默认**禁止**保存并提示；仅在用户明确确认后走 DPAPI 降级；API 层如何传递"用户确认"由 TASK-017 与 API.md 对齐（若 API.md 未定义该参数，**不得私自新增端点/字段**，须先登记 API.md 与基线 ADR，再实现）。
  - 迁移回 CredMan：CredMan 恢复可用后提供"迁移到 Windows 凭据管理器"能力：读 `.bin` → `credWrite` → 成功后删除 `.bin` → 更新 `credential_ref='wincred'`；失败保持原状并提示。
  - 状态暴露：进程内只读状态供 TASK-049/050 的"降级横幅/关于页"使用；对外暴露方式若需新增 API，必须先更新 API.md 并登记，**本任务不得私自扩展对外 API**。
  - 启动后台清理（设计补充，SECURITY.md §6.8）：枚举 `InterviewCopilot:ai-provider:` 前缀 CredMan 条目，与 `ai_provider.code` 集合比对，孤儿凭据删除失败仅 WARN 并下次重试（不阻塞启动）。
- **前置依赖**：TASK-015
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/security/credential/DpapiFallback.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/security/credential/CredentialBackendState.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/security/credential/CredentialService.java`（修改：后端选择/迁移方法）
  - `apps/server/src/main/resources/application.yml`（修改：`secrets` 目录/降级开关）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 模拟 CredMan 不可用（不可用注入开关/测试替身）时应用正常启动，`/health` 为 UP，日志出现降级 WARN 且不阻塞。
  - [ ] 经用户确认后 DPAPI 写入成功：`secrets/<providerCode>.bin` 存在、`credential_ref='dpapi'`、`key_hint` 正确；读取可还原 Key；删除后文件消失。
  - [ ] DPAPI 文件无法被其他 Windows 用户解密（跨用户/拷贝场景验证为失败并提示重新填写，不泄露明文）。
  - [ ] blob 损坏时读取返回 `CONFIG_KEY_UNAVAILABLE`（409 语义），应用不崩溃。
  - [ ] 迁移回 CredMan：CredMan 恢复后迁移成功 → `credential_ref='wincred'`、`.bin` 删除；迁移中途失败保持原状且旧凭据仍可用。
  - [ ] 默认（未经确认）在 CredMan 不可用时保存被拒绝，并返回可读中文提示；未见"静默降级"。
  - [ ] 启动清理任务：孤儿凭据被删除；删除失败仅 WARN 且不影响启动；清理不触碰非本产品 target 前缀的凭据。
  - [ ] Key 明文仍然不落盘/不入日志（`.bin` 为密文，且不进入诊断包）。
- **测试用例**：
  - `UT-CRED-003` — DPAPI 加解密往返、格式版本头、篡改/损坏 blob 失败路径。
  - `IT-CRED-003` — 降级链路：CredMan 不可用探测 → 拒绝保存（默认）→ 确认后 DPAPI 保存 → 读取 → 迁移回 CredMan。
  - `IT-CRED-004` — 启动清理：孤儿凭据删除、非本产品 target 不受影响、失败仅 WARN。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 13」）

---

### TASK-017 供应商 CRUD 服务与 REST 端点（凭据联动）

> Sprint 1 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-017
- **任务名称**：供应商 CRUD 服务与 REST 端点（凭据联动）
- **需求描述**：实现 `provider` 模块：`GET/POST /providers`、`GET/PUT/DELETE /providers/{id}`，`apiKey` 可选写入凭据并更新 `key_hint`，列表/详情只返回 `hasCredential`/`keyHint`（永不含明文与 `credential_ref`），删除时清理凭据。对应 FR-009/FR-010、基线 §7.1、API.md §5.3、ADR-013。
- **技术实现**：
  - `provider/entity/AiProvider`、`dto/{ProviderCreateRequest,ProviderUpdateRequest,ProviderResponse}`、`ProviderRepository`（MyBatis XML `mapper/provider/ProviderMapper.xml`）、`ProviderService`、`ProviderController`（`@RequestMapping("/api/v1/providers")`）。
  - 校验：`code` 2–32 位、`[a-z0-9][a-z0-9-]*`、唯一（冲突 409 `COMMON_CONFLICT`）、不得与内置 code 冲突（API.md §5.3.2）；`protocol` ∈ `OPENAI_COMPATIBLE|ANTHROPIC|GEMINI`；`baseUrl` 合法 URL（允许空字符串的 `openai-compatible` 行按种子约定处理）。
  - 凭据联动：POST/PUT 带 `apiKey` 时先 `CredentialService.save` → 事务内更新 `credential_ref/key_hint`；DB 写失败尽力 `credDelete` 回滚；`apiKey` 为空则不改动凭据；返回体只含 `hasCredential/keyHint`。
  - 删除：先删凭据（幂等）再删供应商（`ai_model` 级联删除由 FK `ON DELETE CASCADE` 保证）；内置供应商允许删除（API.md §5.3.5），种子只在 V2 执行一次、删除后不自动重建；删除前检查是否被进行中请求引用（无则直接删）。
  - 更新语义：PUT 部分字段覆盖；`enabled` 切换；`sortOrder`；`extraHeaders` JSON 校验；`name` 非空。
  - 错误处理沿用 `BusinessException` + 统一响应；不泄漏上游/凭据信息。
- **前置依赖**：TASK-015、TASK-008
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/provider/{ProviderController,ProviderService,ProviderRepository}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/provider/entity/AiProvider.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/provider/dto/*.java`（新增）
  - `apps/server/src/main/resources/mapper/provider/ProviderMapper.xml`（新增）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `GET /api/v1/providers` 返回 5 个内置供应商，字段含 `hasCredential`/`keyHint`/模型数，**不含** `apiKey`/`credentialRef`（逐字段断言）。
  - [ ] `POST /providers` 创建成功（201 或 200 按 API.md），带 `apiKey` 时凭据写入且 `hasCredential=true`、`keyHint` 为末 4 位；不带 `apiKey` 时为 false。
  - [ ] 重复 `code` 返回 409 `COMMON_CONFLICT`；非法 `code`/`protocol`/`baseUrl` 返回 400 `COMMON_VALIDATION_FAILED` 且 `details.fields` 指明字段。
  - [ ] `PUT /providers/{id}` 更新字段生效；带新 `apiKey` 覆盖凭据并更新 `key_hint`；空 `apiKey` 不破坏原凭据。
  - [ ] `DELETE /providers/{id}` 删除行、级联删除其模型、CredMan/DPAPI 凭据被清理；内置供应商删除后列表减少且重启不重建。
  - [ ] 凭据写入失败（模拟）时返回 `CONFIG_CREDENTIAL_WRITE_FAILED`，DB 中 `key_hint/credential_ref` 不被修改。
  - [ ] 日志/响应中无 Key 明文；`ai_provider` 表 `credential_ref/key_hint` 值与实际后端一致。
  - [ ] 所有端点带令牌鉴权，缺少令牌 401（复用 TASK-008 过滤器）。
- **测试用例**：
  - `UT-PROV-001` — code/protocol/baseUrl 校验规则与冲突判定（含内置 code 冲突）。
  - `UT-PROV-002` — DTO ↔ 实体映射：响应永不包含 `apiKey/credentialRef`。
  - `IT-PROV-001` — 创建→查询→更新（含 apiKey 覆盖）→删除全链路，断言凭据与 DB 状态。
  - `IT-PROV-002` — 删除级联模型 + 凭据清理 + 内置供应商删除不重建。
  - `IT-PROV-003` — 凭据写失败回滚：`key_hint/credential_ref` 不变，返回 `CONFIG_CREDENTIAL_WRITE_FAILED`。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 14」）

---

### TASK-018 模型 CRUD、模型同步与聚合端点

> Sprint 1 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-018
- **任务名称**：模型 CRUD、模型同步与聚合端点
- **需求描述**：实现 `ai_model` 的 CRUD 与查询：`GET/POST /providers/{id}/models`、`PUT/DELETE /models/{id}`、`GET /models?enabledOnly=true`；实现 `POST /providers/{id}/models/sync`（拉取远端模型并 upsert，返回 `{imported,updated,items}`）。对应 FR-009、基线 §6.1/§7.1、API.md §5.3.7–5.3.9/§5.4。
- **技术实现**：
  - `provider/entity/AiModel`、`ModelService`、`ModelRepository`、`ModelController`（`/models/**`）；Mapper XML `mapper/provider/ModelMapper.xml`。
  - `unique(provider_id, model_key)` 冲突 → 409 `COMMON_CONFLICT`；`provider_id` 不存在 → 404 `COMMON_NOT_FOUND`。
  - `is_default`：同一供应商下至多一个默认模型，设置新默认时在事务内清除旧默认（实现约定，任务报告记录）；`GET /models?enabledOnly=true` 仅返回 `enabled=1` 且供应商启用的模型，按 `sort_order/display_name` 排序。
  - 手工新增模型：`model_key` 必填、`display_name` 必填、`context_window`/`max_output_tokens` 可选正整数、`default_temperature` 0–2、`supports_stream`/`supports_reasoning` 布尔映射 0/1。
  - 同步：调用 `AiProtocolAdapter.listModels(ProviderRuntimeConfig)`（接口在 TASK-019，本任务先按接口签名编程并以测试桩验证；真实适配器在 TASK-020–022 接入后由 TASK-023 端到端验证）；upsert 策略：按 `model_key` 新增/更新（不删除远端已消失的模型，返回 `updated` 数）；同步失败返回上游错误码（`AI_PROVIDER_AUTH_FAILED`/`AI_PROVIDER_BAD_RESPONSE` 等）。
  - 删除模型时若为默认模型，需清理默认标记并记录（不自动指定新默认，避免隐式行为）。
- **前置依赖**：TASK-017
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/provider/{ModelController,ModelService,ModelRepository}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/provider/entity/AiModel.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/provider/dto/*Model*.java`（新增）
  - `apps/server/src/main/resources/mapper/provider/ModelMapper.xml`（新增）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `POST /providers/{id}/models` 新增模型成功，重复 `model_key` 返回 409；`provider_id` 不存在返回 404。
  - [ ] `PUT /models/{id}` 更新显示名/默认/启用/温度等字段生效；设置新默认后同供应商旧默认被清除（列表断言仅 1 个 `isDefault=true`）。
  - [ ] `DELETE /models/{id}` 删除成功；删除默认模型后该供应商无默认标记，无隐式指定。
  - [ ] `GET /models?enabledOnly=true` 只返回启用模型且供应商必须启用；`GET /providers/{id}/models` 返回该供应商全部模型。
  - [ ] `POST /providers/{id}/models/sync` 在桩上游下返回 `{imported,updated,items}` 计数正确；重复同步第二次 `imported=0`、`updated` 为变化数。
  - [ ] 同步遇到上游 401/不可解析响应时返回 `AI_PROVIDER_AUTH_FAILED`/`AI_PROVIDER_BAD_RESPONSE`，不落半更新数据（事务回滚）。
  - [ ] 删除供应商时其模型被级联删除（FK 生效断言）。
- **测试用例**：
  - `UT-MODEL-001` — 字段校验（model_key/温度/正整数）与 `unique(provider_id, model_key)` 冲突。
  - `UT-MODEL-002` — 单默认模型语义（设置/清除）与 `enabledOnly` 过滤逻辑。
  - `IT-MODEL-001` — 模型 CRUD 全链路 + 供应商删除级联。
  - `IT-MODEL-002` — 同步 upsert 计数与失败回滚（桩上游）。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 15」）

---

### TASK-019 AI 适配器接口与运行时装配（AiProtocolAdapter/ProviderRuntimeConfig/AiStreamEvent/异常归一化）

> Sprint 1 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-019
- **任务名称**：AI 适配器接口与运行时装配（AiProtocolAdapter/ProviderRuntimeConfig/AiStreamEvent/异常归一化）
- **需求描述**：按基线 §8 定义适配器 SPI 与运行时模型：`AiProtocolAdapter` 接口、`ProviderRuntimeConfig`（provider 行 + 解密后 key + 模型参数）、`AiStreamEvent` sealed 接口、`AiProviderException` 错误码归一化、`CancellationToken` 注册表，以及统一超时/重试策略与用量估算基础设施。对应 FR-008、基线 §8、ADR-008。
- **技术实现**：
  - `ai/adapter/AiProtocolAdapter`：方法签名与基线 §8 逐字一致（`protocol()`、`streamChat(cfg, req, Consumer<AiStreamEvent>, CancellationToken)`、`testConnection(cfg)`、`listModels(cfg)`）。
  - `ai/adapter/model`：`ProviderProtocol` 枚举（OPENAI_COMPATIBLE/ANTHROPIC/GEMINI）、`ProviderRuntimeConfig`（provider 行字段 + `apiKey`（仅内存，`toString` 脱敏）+ 模型参数）、`AiChatRequest`（messages/温度/最大输出/是否流式）、`AiStreamEvent` sealed（`TextDelta`/`ReasoningDelta`/`Usage(prompt,completion,estimated)`/`Completed(finishReason)`）、`ProbeResult`、`RemoteModel`、`CancellationToken`、`AiProviderException(errorCode, retryable, upstreamStatus)`。
  - `ai/AiStreamService` 的公共策略抽取：`TimeoutPolicy`（连接 10 s、首包 30 s、流空闲 60 s、整体 300 s，均来自 `AppProperties`，键名与基线一致）、`RetryPolicy`（仅未产生 delta 且错误可重试时重试 ≤2 次，退避 500/1500 ms + 抖动；429 尊重 `Retry-After` ≤10 s；流中断不重试）。
  - `ai/TokenEstimator`：`ceil(字符数/4)`，标记 `usage_estimated`（V0.1 不引入 tokenizer）。
  - `ai/CancellationTokenRegistry`：`requestId → CancellationToken` 注册/注销/取消，线程安全，取消关闭底层流。
  - `ai/AiAdapterFactory`：按 `ProviderProtocol` 选择适配器（Spring 注入 `List<AiProtocolAdapter>`）；`ProviderRuntimeConfig` 装配时从 `CredentialService` 解密 key（不缓存明文超过 5 min；用后清引用），装配失败 → `CONFIG_KEY_UNAVAILABLE`。
  - 使用 Java 21 `HttpClient`（ADR-008），异步回调 + 虚拟线程，不引入 WebFlux。
- **前置依赖**：TASK-006、TASK-015
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/ai/adapter/{AiProtocolAdapter,ProviderProtocol}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/ai/adapter/model/{ProviderRuntimeConfig,AiChatRequest,AiStreamEvent,ProbeResult,RemoteModel,CancellationToken,AiProviderException}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/ai/{AiStreamService,TokenEstimator,CancellationTokenRegistry,AiAdapterFactory}.java`（新增，策略与工厂骨架）
  - `apps/server/src/main/java/com/interviewcopilot/common/config/AppProperties.java`（修改：AI 超时/重试参数）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 接口/类型签名与基线 §8 一致（逐字段/逐方法比对，含 sealed interface 的四个实现与 `errorCode/retryable/upstreamStatus`）。
  - [ ] `TimeoutPolicy` 四类超时取默认值 10/30/60/300 s，且可由 `application.yml` 覆盖；越界配置有校验。
  - [ ] `RetryPolicy`：未产生 delta 且可重试 → 最多 2 次、退避 500/1500 ms + 抖动；已产生 delta 或流中断 → 不再重试；429 使用 `Retry-After` 且上限 10 s（单测断言时序边界）。
  - [ ] `CancellationTokenRegistry`：注册/取消/注销线程安全；取消后适配器停止读取上游（测试桩断言）；未注册 requestId 取消返回可预期结果。
  - [ ] `ProviderRuntimeConfig` 的 `toString`/日志不输出明文 key；key 解析失败返回 `CONFIG_KEY_UNAVAILABLE`。
  - [ ] `AiAdapterFactory` 能按 protocol 返回对应适配器；未知 protocol 抛出明确异常。
  - [ ] `TokenEstimator`：字符数 1/4/5/100 → 估算值符合 `ceil(chars/4)` 且标记估算。
  - [ ] 编译不依赖第三方 HTTP 客户端库（仅 JDK 21 `HttpClient`）。
- **测试用例**：
  - `UT-AI-001` — 适配器接口/事件 sealed 类型/`ProviderRuntimeConfig` 脱敏与 key 解析失败。
  - `UT-AI-002` — 超时策略默认值/覆盖校验；重试策略边界的时序断言（含 429 Retry-After 上限）。
  - `IT-AI-001` — `CancellationToken` 取消后上游读取停止、注册表并发安全。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 16」）

### TASK-020 OpenAI 兼容协议适配器（OpenAI/DeepSeek/自定义）

> Sprint 1 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-020
- **任务名称**：OpenAI 兼容协议适配器（OpenAI/DeepSeek/自定义）
- **需求描述**：实现 `OpenAiCompatibleAdapter`，覆盖 OpenAI、DeepSeek 与自定义 OpenAI 兼容端点：`POST {baseUrl}/chat/completions`（`Authorization: Bearer`），解析 `data:` 行、`[DONE]`、`choices[0].delta.content`/`delta.reasoning_content` 与末尾 `usage`；请求带 `stream_options.include_usage=true`，供应商不支持时容错忽略。对应 FR-008、基线 §8、AI-INTEGRATION.md。
- **技术实现**：
  - 解析 SSE 行：按 `data:` 前缀切分，忽略空行与注释 `: keep-alive`；`[DONE]` → `Completed(finishReason=当前 finish_reason 或 stop)`；`delta.content` → `TextDelta`；`delta.reasoning_content` → `ReasoningDelta`；`usage`（prompt_tokens/completion_tokens）→ `Usage(estimated=false)`。
  - 请求体组装：model/messages/temperature/max_tokens/stream=true + `stream_options.include_usage`；`extra_headers` 合并（来自 provider 配置，禁止覆盖鉴权头）。
  - 错误映射：HTTP 401/403 → `AI_PROVIDER_AUTH_FAILED`；429 → `AI_PROVIDER_RATE_LIMITED`（带 `Retry-After`）；4xx 其它 → `AI_PROVIDER_BAD_RESPONSE`；5xx → `AI_PROVIDER_CONNECT_FAILED`（retryable）；超时按基线四类分别映射 `AI_PROVIDER_TIMEOUT`；上下文超限（400 且报文提示 tokens）→ `AI_PROVIDER_CONTEXT_TOO_LONG`。上游原始报文不得直接透传（脱敏）。
  - `testConnection`：**只走** `GET {baseUrl}/models`（不产生对话费用）；模型列表不可用时按错误码上报（404→`AI_PROVIDER_BAD_RESPONSE` 提示手工添加），**不降级发起对话请求**（TASK-023 实测修正：降级会产生费用并掩盖真实错误码）。`listModels`：`GET {baseUrl}/models` 解析 `data[].id`。
  - 使用 JDK 21 `HttpClient` 流式 `ofLines`/`BodySubscriber`，按 `TimeoutPolicy` 控制首包/空闲超时；取消时关闭响应流。
- **前置依赖**：TASK-019
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/ai/adapter/OpenAiCompatibleAdapter.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/ai/adapter/openai/*.java`（新增：请求/响应 DTO 与 SSE 解析器）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 桩上游返回标准 OpenAI 流时，事件序列为 `TextDelta`（多次）→ `Usage`（有 usage 时）→ `Completed`；文本与预期拼接一致。
  - [ ] 桩上游返回 `delta.reasoning_content` 时产生 `ReasoningDelta`，不与正文混淆。
  - [ ] `[DONE]`、无 `usage`、`finish_reason=length` 三种变体均能正确结束（`Completed(finishReason=length)`）。
  - [ ] 401/429/500/超时/非法 JSON 分别映射为基线 §7.4 对应错误码；错误信息不含上游 Key/原始报文。
  - [ ] `testConnection` 优先走模型列表（桩断言未发起对话请求）；`listModels` 解析并返回模型列表。
  - [ ] 取消后底层流关闭、后续不再产生事件（桩断言连接被中断）。
- **测试用例**：
  - `UT-OPENAI-001` — SSE 行解析：data/[DONE]/content/reasoning_content/usage/异常行容错。
  - `UT-OPENAI-002` — 请求体组装（stream_options、extra_headers 合并、模型/温度）与错误码映射。
  - `IT-OPENAI-001` — `HttpServer` 桩流式全链路（含 reasoning、usage、finishReason 变体与取消）。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 17」）

---

### TASK-021 Anthropic 协议适配器

> Sprint 1 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-021
- **任务名称**：Anthropic 协议适配器
- **需求描述**：实现 `AnthropicAdapter`：`POST {baseUrl}/v1/messages`，鉴权 `x-api-key` + `anthropic-version: 2023-06-01`，解析 `message_start`/`content_block_delta`（`text_delta`、`thinking_delta`）/`message_delta.usage.output_tokens`/`message_stop`，归一化为统一事件。对应 FR-008、基线 §8。
- **技术实现**：
  - 请求体：`model`/`max_tokens`/`system`（来自上下文装配的 systemPrompt）/`messages`（user/assistant 交替）/`temperature`/`stream:true`。
  - 事件解析：`message_start` → 记录 usage.prompt_tokens；`content_block_delta.text_delta` → `TextDelta`；`thinking_delta` → `ReasoningDelta`；`message_delta` → usage.output_tokens 累积；`message_stop` → `Completed`；`error` 事件 → 映射错误码。
  - 错误映射：401/403 → `AI_PROVIDER_AUTH_FAILED`；429 → `AI_PROVIDER_RATE_LIMITED`；`overloaded_error` → `AI_PROVIDER_RATE_LIMITED`；超时按四类；无法解析 → `AI_PROVIDER_BAD_RESPONSE`。
  - `testConnection`：`GET {baseUrl}/v1/models`（带 `x-api-key` + `anthropic-version`）；`listModels` 解析 `data[].id`；不支持时返回 `AI_PROVIDER_BAD_RESPONSE` 并提示手工添加（基线 §8）。
  - 复用 TASK-019 的超时/重试/取消基础设施；Key 不写日志。
- **前置依赖**：TASK-019
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/ai/adapter/AnthropicAdapter.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/ai/adapter/anthropic/*.java`（新增：DTO 与事件解析器）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 桩上游返回 Anthropic 事件序列时，`TextDelta`/`ReasoningDelta`/`Usage`/`Completed` 归一化正确，文本拼接与预期一致。
  - [ ] 请求头含 `x-api-key` 与 `anthropic-version: 2023-06-01`（桩断言）；鉴权头不被 `extra_headers` 覆盖。
  - [ ] `message_start` 的 prompt_tokens 与 `message_delta` 的 output_tokens 合并为一条 `Usage`（不重复上报）。
  - [ ] `error` 事件/401/429/超时映射到基线错误码；`message_stop` 缺失但流正常结束时按终止语义处理并记录 WARN。
  - [ ] `testConnection` 走 `/v1/models`；`listModels` 正确解析；不支持时返回 `AI_PROVIDER_BAD_RESPONSE`。
- **测试用例**：
  - `UT-ANTHROPIC-001` — 事件解析（message_start/content_block_delta/message_delta/message_stop/error）。
  - `UT-ANTHROPIC-002` — 请求体与请求头组装、usage 合并去重。
  - `IT-ANTHROPIC-001` — `HttpServer` 桩流式全链路 + 错误/取消路径。
- **当前状态**：DONE（2026-12-02；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 18」）

---

### TASK-022 Gemini 协议适配器

> Sprint 1 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-022
- **任务名称**：Gemini 协议适配器
- **需求描述**：实现 `GeminiAdapter`：`POST {baseUrl}/models/{model}:streamGenerateContent?alt=sse`，鉴权 `x-goog-api-key`，解析 `candidates[0].content.parts[].text`、`usageMetadata` 与结束 `finishReason`，归一化为统一事件。对应 FR-008、基线 §8。
- **技术实现**：
  - 请求体：`contents`（按 user/model 角色映射）、`systemInstruction`、`generationConfig{temperature,maxOutputTokens}`；`alt=sse` 流式。
  - 解析：逐条 JSON 的 `candidates[0].content.parts[].text` → `TextDelta`；`usageMetadata{promptTokenCount,candidatesTokenCount}` → `Usage`；`finishReason`（STOP/MAX_TOKENS/SAFETY/OTHER）→ 映射 `stop|length|error` 后 `Completed`。
  - 错误映射：400（API key invalid）→ `AI_PROVIDER_AUTH_FAILED`；403 → `AI_PROVIDER_AUTH_FAILED`；429 → `AI_PROVIDER_RATE_LIMITED`；5xx/超时按基线；无法解析 → `AI_PROVIDER_BAD_RESPONSE`。
  - `testConnection`/`listModels`：`GET {baseUrl}/models`（`x-goog-api-key`），解析模型名（去掉 `models/` 前缀）。
  - 安全性：不对 `safetyRatings` 做绕过/规避处理，只如实映射（不违反产品红线与供应商策略）。
- **前置依赖**：TASK-019
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/ai/adapter/GeminiAdapter.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/ai/adapter/gemini/*.java`（新增：DTO 与解析器）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 桩上游返回 Gemini SSE 分片时 `TextDelta` 拼接正确，`usageMetadata` 映射为 `Usage`，`finishReason` 映射为 `stop|length|error`。
  - [ ] URL 含 `alt=sse` 且模型名路径正确（桩断言）；请求头含 `x-goog-api-key`。
  - [ ] 400/403/429/超时/非法 JSON 映射到基线错误码，输出不含 Key。
  - [ ] `listModels` 解析 `models/xxx` 前缀并返回 `RemoteModel`；`testConnection` 可用。
  - [ ] `finishReason=SAFETY` 时按 `Completed(error)` 语义处理并在消息状态/日志中体现（不静默当作成功）。
- **测试用例**：
  - `UT-GEMINI-001` — 分片解析、parts 合并、usage/finishReason 映射。
  - `UT-GEMINI-002` — 请求 URL/请求头/请求体组装与错误映射。
  - `IT-GEMINI-001` — `HttpServer` 桩流式全链路 + SAFETY/超时/取消路径。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 19」）

---

### TASK-023 供应商连通性测试与模型列表探针

> Sprint 1 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-023
- **任务名称**：供应商连通性测试与模型列表探针
- **需求描述**：实现 `POST /providers/{id}/test`（`{ok,latencyMs,models?}`，优先走模型列表以不产生对话费用）与 `POST /providers/{id}/models/sync` 的适配器联动，补齐"配置→测试→同步模型"闭环。对应 FR-009、基线 §7.1/§8、API.md §5.3.6/§5.3.7。
- **技术实现**：
  - `ProviderProbeService`：按 provider 的 protocol 取适配器 → 解析 `ProviderRuntimeConfig`（含解密 key）→ 调 `testConnection`；记录 `latencyMs`（毫秒，四舍五入）；成功时附 `models`（能力允许时）。
  - 失败映射：无凭据 → `CONFIG_KEY_UNAVAILABLE`；鉴权失败 → `AI_PROVIDER_AUTH_FAILED`；网络不可达 → `AI_PROVIDER_CONNECT_FAILED`；超时 → `AI_PROVIDER_TIMEOUT`；不支持模型列表 → 返回 `ok=true` + 无 `models`（按 API.md 约定）或 `AI_PROVIDER_BAD_RESPONSE`（按 API.md 最终约定，任务报告记录）。
  - 测试请求有独立超时（连接 10 s/整体 30 s），不占用对话超时参数；不写对话消息、不产生 `ai_call_log` 的对话记录（如记录，则 status=PROBE 且不含内容）。
  - 模型同步：复用 TASK-018 的 upsert，但由本任务完成"适配器 → 同步服务"编排与错误传播；同步后更新 `ai_model` 并返回计数。
  - 安全：探针结果不返回 Key/上游原始报文；`models?` 仅返回模型标识与显示名。
- **前置依赖**：TASK-017、TASK-020、TASK-021、TASK-022
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/provider/ProviderProbeService.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/provider/ProviderController.java`（修改：test 端点）
  - `apps/server/src/main/java/com/interviewcopilot/provider/ModelService.java`（修改：sync 编排）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `POST /providers/{id}/test` 在桩上游下返回 `{ok:true,latencyMs>=0,models?}`；HTTP 状态与 API.md 一致。
  - [ ] 无凭据 → `CONFIG_KEY_UNAVAILABLE`；错误 Key → `AI_PROVIDER_AUTH_FAILED`；不可达 → `AI_PROVIDER_CONNECT_FAILED`；超时 → `AI_PROVIDER_TIMEOUT`（逐项用例）。
  - [ ] 探针优先请求模型列表端点（桩断言未发起对话补全请求），不产生对话费用。
  - [ ] 探针超时独立于对话超时配置（5 s 内返回超时错误，不挂起 300 s）。
  - [ ] `POST /providers/{id}/models/sync` 通过真实适配器接口完成 upsert 并返回计数；失败时不产生半更新。
  - [ ] 响应/日志不含 Key 与上游原始报文。
- **测试用例**：
  - `UT-AI-003` — 探针结果映射（ok/latency/错误码分支）与"优先模型列表"决策逻辑。
  - `IT-AI-002` — 三协议桩上游的 `/providers/{id}/test` 端点级验证。
  - `IT-AI-003` — `/providers/{id}/models/sync` 适配器联动与失败回滚。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 20」）

---

### TASK-024 提示词模板、上下文装配与 Token 估算

> Sprint 1 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-024
- **任务名称**：提示词模板、上下文装配与 Token 估算
- **需求描述**：实现 `GET /prompts` 与提示词模板服务；实现 `PromptAssembler`：`systemPrompt(会话覆盖 > 模板 > 默认)` + 最近 `chat.contextMessageLimit`（默认 20）条 `COMPLETED` 消息 + 当前问题；按字符预算 `context_window * 3` 截断最旧消息并记录日志；模板变量 `{{question}}`/`{{context}}`/`{{scene}}`。对应 FR-011、基线 §8、API.md §5.5。
- **技术实现**：
  - `prompt/PromptService`、`PromptRepository`、`PromptController`（`GET /api/v1/prompts`，返回内置 3 条 + 自定义；字段对齐 API.md §5.5）。
  - `ai/PromptAssembler`：模板选择优先级；变量替换（`{{question}}`/`{{context}}`/`{{scene}}`；未定义变量保留原样并 WARN）；上下文拼装：从 `chat_message` 取该会话最近 N 条 `status=COMPLETED` 消息（按 seq 升序），当前问题追加为最后一条 user 消息。
  - 截断策略：估算总字符 → 与 `model.context_window * 3` 比较（context_window 为空时使用保守默认值并在日志说明）→ 逐条移除最旧消息直至满足；截断时记录 `TRUNCATED` 日志（不打印消息内容）；上下文条数受 `chat.contextMessageLimit` 限制且可从设置读取。
  - `TokenEstimator`（TASK-019）用于估算与 `usage_estimated`；本任务负责把估算值写入装配结果供 TASK-027 使用。
  - 提示词模板内容：内置 3 条已由 V2 种子写入，本任务不修改种子；若 PRD/AI-INTEGRATION 给出完整文本差异，以基线 §6.2 为准（V0.1 只读）。
- **前置依赖**：TASK-007、TASK-019
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/prompt/{PromptService,PromptRepository,PromptController}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/prompt/entity/PromptTemplate.java`（新增）
  - `apps/server/src/main/resources/mapper/prompt/PromptMapper.xml`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/ai/PromptAssembler.java`（新增）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `GET /prompts` 返回 3 条内置模板（`QA_DEFAULT`/`MOCK_INTERVIEWER`/`WRITTEN_TEST_TUTOR`），字段与 API.md 一致，scene 与基线 §6.2 一致。
  - [ ] 模板优先级：会话 `systemPrompt` 覆盖模板内容；无覆盖时用 `promptCode` 模板；均无时用默认 `QA_DEFAULT`（逐场景断言）。
  - [ ] 变量替换正确：`{{question}}`/`{{context}}`/`{{scene}}` 被替换；未知变量保留并记录 WARN（不抛异常）。
  - [ ] 上下文装配：默认最近 20 条 `COMPLETED` 消息，按 seq 升序；`STREAMING/FAILED/CANCELLED` 消息被排除。
  - [ ] 超预算截断：构造超 `context_window*3` 字符的会话，装配结果满足预算，最旧消息被移除且日志有 `TRUNCATED` 记录（无消息内容泄漏）。
  - [ ] `chat.contextMessageLimit` 修改后装配条数随之变化（设置联调）。
  - [ ] 装配结果含估算 token 数（`ceil(chars/4)`）供用量记录使用。
- **测试用例**：
  - `UT-PROMPT-001` — 模板选择优先级与变量替换（含未知变量）。
  - `UT-PROMPT-002` — 上下文消息筛选（状态/条数/排序）与字符预算截断。
  - `UT-PROMPT-003` — TokenEstimator 与装配结果 token 估算一致性。
  - `IT-PROMPT-001` — `GET /prompts` 契约与内置模板数据。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 21」）

---

### TASK-025 设置服务与默认设置项校验

> Sprint 1 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-025
- **任务名称**：设置服务与默认设置项校验
- **需求描述**：实现 `GET /settings`（全量设置 `{key:value}`）与 `PUT /settings`（部分更新 `{items:{key:value}}`），落地默认设置项读取与值校验（主题/语言/上下文条数/自动标题/悬浮窗透明度/置顶/快捷键/隐私开关/托盘开关）。对应 FR-009、基线 §6.2/§7.1、API.md §5.2。
- **技术实现**：
  - `settings/SettingService`、`SettingRepository`（MyBatis `mapper/settings/SettingMapper.xml`）、`SettingController`（`/api/v1/settings`）。
  - 读取：全量返回 `{key:value}`（字符串值，按 API.md 映射为对应类型时以 API.md 为准）；缺失键回退到基线 §6.2 默认值（不静默写库，除非 PUT 显式设置）。
  - 校验规则（白名单 + 类型/范围）：`app.theme` ∈ `system|light|dark`；`app.language` 固定 `zh-CN`（V0.1 只允许该值）；`chat.contextMessageLimit` 1–100；`chat.autoTitle` 布尔；`ui.floating.opacity` 0.6–1.0；`ui.floating.alwaysOnTop` 布尔；`ui.shortcut.*` 非空且格式合法（具体 accelerator 校验在 TASK-045）；`privacy.logPromptContent` 布尔；`tray.enabled` 布尔；`ai.defaultProviderId`/`ai.defaultModelKey` 允许空或合法引用（存在性校验，允许指向禁用项但记录 WARN）。
  - 未知键：PUT 拒绝 400 `COMMON_VALIDATION_FAILED`（`details.fields` 给出未知键），避免脏数据。
  - 写入：事务内 upsert（`ON CONFLICT DO UPDATE` 等价 MyBatis 实现）+ 更新 `updated_at`；部分更新只影响传入键。
  - 隐私默认：`privacy.logPromptContent=false` 不得被默认改写为 true。
- **前置依赖**：TASK-007
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/settings/{SettingService,SettingRepository,SettingController}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/settings/entity/AppSetting.java`（新增）
  - `apps/server/src/main/resources/mapper/settings/SettingMapper.xml`（新增）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `GET /settings` 返回基线 §6.2 的 **12** 个默认键（种子数据，键名与 TASK-007 验收清单一致），值正确（如 `ui.shortcut.toggleFloating=CommandOrControl+Shift+Space`）。
  - [ ] `PUT /settings` 部分更新只影响传入键，其余键不变；`updated_at` 被更新；重启后值保持。
  - [ ] 非法值（theme 非枚举、opacity 0.5、contextMessageLimit 0/101、language 非 zh-CN）返回 400 且 `details.fields` 指明键与原因。
  - [ ] 未知键 PUT 返回 400，不写入数据库。
  - [ ] 布尔值在 DB 为 0/1、接口按 API.md 约定呈现（字符串或布尔，以 API.md 为准并记录）。
  - [ ] `privacy.logPromptContent` 默认 false，未显式设置前后端不打印提示词/回答内容。
- **测试用例**：
  - `UT-SET-001` — 白名单/类型/范围校验（逐键合法与非法值）。
  - `UT-SET-002` — 部分更新合并逻辑与 `updated_at` 语义。
  - `IT-SET-001` — `GET/PUT /settings` 契约、持久化与重启保持。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 22」）

---

### TASK-026 会话/消息服务与 REST 端点

> Sprint 1 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-026
- **任务名称**：会话/消息服务与 REST 端点
- **需求描述**：实现 `chat_session`/`chat_message` 的服务与 REST 端点：新建/列表（分页+搜索+归档过滤）/详情/改名/置顶/归档/删除（级联消息）/消息列表（`afterSeq` 增量）/清空消息；`seq` 按会话连续分配。对应 FR-011/FR-015、基线 §6.1/§7.1、API.md §5.6/§5.7。
- **技术实现**：
  - `chat/entity/{ChatSession,ChatMessage}`、`SessionRepository`/`MessageRepository`（MyBatis XML `mapper/chat/*.xml`）、`SessionService`/`MessageService`、`ChatController`（`/api/v1/chat/sessions/**`）。
  - 会话：`POST /chat/sessions` 支持可选 `title/scene/providerId/modelKey/promptCode`；标题为空且 `chat.autoTitle=true` 时由首条问题前 30 字生成（实际标题生成在 TASK-039 完善，本任务先支持"创建时传入/默认标题"）；`GET` 分页 `page/size`（size 默认 20、最大 100）、`keyword` 模糊匹配标题、`archived` 过滤；`PATCH` 改名/置顶/归档；`DELETE` 级联消息（FK CASCADE）。
  - 消息：`GET /chat/sessions/{id}/messages` 支持 `afterSeq` 增量；`DELETE` 清空消息并重置 `message_count`（seq 是否重置在任务报告记录，推荐保留单调递增避免重复 seq）；`seq` 分配在单写者下由事务内 `SELECT MAX(seq)+1` 完成（Hikari max=1 保证串行）。
  - `message_count`/`last_message_at` 随消息写入/删除更新（事务内）；分页响应 `{items,total,page,size}`。
  - 错误：会话不存在 404 `COMMON_NOT_FOUND`；`afterSeq` 非法（负数）400；分页越界按 API.md 约定。
- **前置依赖**：TASK-007、TASK-025
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/chat/{ChatController,SessionService,MessageService,SessionRepository,MessageRepository}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/chat/entity/{ChatSession,ChatMessage}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/chat/dto/*.java`（新增）
  - `apps/server/src/main/resources/mapper/chat/{SessionMapper,MessageMapper}.xml`（新增）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `POST /chat/sessions` 创建成功并返回 id/标题/scene/时间戳；`GET` 分页返回 `{items,total,page,size}` 且按 `last_message_at DESC` 排序。
  - [ ] `keyword` 搜索命中标题子串；`archived` 过滤正确（未归档/已归档两类）。
  - [ ] `PATCH` 改名/置顶/归档生效并反映在列表与详情；置顶会话排在最前（API.md 排序约定）。
  - [ ] `DELETE /chat/sessions/{id}` 级联删除消息；删除不存在会话 404。
  - [ ] 消息 `seq` 从 1 连续递增且 `UNIQUE(session_id, seq)` 不冲突（并发写由单写者保证）；`afterSeq` 增量只返回更大 seq。
  - [ ] 清空消息后 `message_count=0` 且消息列表为空；`last_message_at` 更新符合 API.md。
  - [ ] 非法分页（page=0、size>100）按 API.md 约定处理（400 或截断，任务报告记录）。
  - [ ] `message_count` 与实际消息数一致（增删后断言）。
- **测试用例**：
  - `UT-SESS-001` — seq 分配与 `UNIQUE(session_id, seq)` 语义、消息状态/角色枚举校验。
  - `UT-SESS-002` — 分页参数归一化、keyword 转义（`%`/`_`）与排序规则。
  - `IT-SESS-001` — 会话 CRUD 全链路 + 分页搜索 + 归档过滤。
  - `IT-SESS-002` — 消息追加/afterSeq 增量/清空 + `message_count`/`last_message_at` 一致性。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 23」）

---

### TASK-027 SSE 流式问答服务端（事件协议/心跳/取消/用量）

> Sprint 1 ｜ 预估 2d ｜ 优先级 P0

- **任务 ID**：TASK-027
- **任务名称**：SSE 流式问答服务端（事件协议/心跳/取消/用量）
- **需求描述**：实现核心接口 `POST /api/v1/chat/completions`：校验请求 → 装配上下文 → 调用适配器 → 以 SSE 发送 `start/delta/reasoning/usage/done/error` 六类事件（15 s 注释心跳），落库会话/消息与 `ai_call_log`，支持 `POST /chat/requests/{requestId}/cancel`、客户端断开取消上游、`requestId` 幂等（重复 409）、非流式模式。对应 FR-011/FR-012、基线 §7.2/§7.3/§8、ADR-007。
- **技术实现**：
  - `ai/SseStreamWriter`：写 `event:`/`data:` JSON（UTF-8），响应头 `Content-Type: text/event-stream;charset=UTF-8`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`；每 15 s 发送 `: ping` 注释；异常时只发 `error` 后立即结束（不再发 `done`）；正常结束发 `done{assistantMessageId,finishReason,latencyMs}`。
  - `ai/AiStreamService`（或 `ChatService` 编排）：校验 `requestId` 全局唯一（DB/内存注册表，重复 409 `COMMON_CONFLICT`）、`providerId+modelKey` 必填且启用、有可用凭据（否则 `AI_PROVIDER_DISABLED`/`CONFIG_KEY_UNAVAILABLE`）；`sessionId` 为空则自动建会话（标题取问题前 30 字）。
  - 消息落库：`start` 事件含 `sessionId/userMessageId/assistantMessageId`；assistant 消息先 `PENDING→STREAMING`，结束时 `COMPLETED`/`CANCELLED`/`FAILED`；`content` 增量更新策略（按批/结束统一 update 由任务报告决定）与 `reasoning_content` 分开存。
  - 取消：`requestId → CancellationToken`（TASK-019 注册表）；`POST /chat/requests/{requestId}/cancel` 触发取消 → SSE 发 `done(finishReason=cancelled)`，消息 `CANCELLED` 且保留已生成内容；客户端断开（`onCompletion/onError`）→ 同上取消上游。
  - 用量：适配器返回 usage 则记录 `prompt_tokens/completion_tokens/total_tokens`，否则按 `ceil(chars/4)` 估算并置 `usage_estimated=1`；写 `ai_call_log`（不含提示词/回答内容，隐私）。
  - 非流式：`stream=false` 时返回普通 JSON `{message:{...}}`（按基线 §7.2）。
  - 错误：流内错误只发 `error{code,message,retryable}`；上游报文脱敏；`TraceId` 关联。
- **前置依赖**：TASK-019、TASK-020、TASK-021、TASK-022、TASK-024、TASK-026
- **修改文件**：
  - `apps/server/src/main/java/com/interviewcopilot/ai/{AiStreamService,SseStreamWriter}.java`（新增）
  - `apps/server/src/main/java/com/interviewcopilot/chat/ChatController.java`（修改：`POST /chat/completions`、`/requests/{requestId}/cancel`）
  - `apps/server/src/main/java/com/interviewcopilot/chat/ChatService.java`（新增：编排/落库）
  - `apps/server/src/main/java/com/interviewcopilot/ai/UsageRecorder.java`（新增）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 一次正常流式对话事件的顺序与内容符合基线 §7.3：`start`（含三个 id）→ 多个 `delta` → 可选 `reasoning` → `usage` → `done`（`finishReason=stop|length`、`latencyMs`）。
  - [ ] 响应头与心跳：`text/event-stream;charset=UTF-8`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`；空闲 15 s 出现 `: ping`。
  - [ ] 用户消息与 assistant 消息落库，assistant 状态最终为 `COMPLETED`，`ai_call_log` 有对应记录且**不含**提示词/回答内容。
  - [ ] 取消：调用 cancel 后收到 `done(cancelled)`，消息状态 `CANCELLED` 且已生成内容保留；上游连接被关闭（桩断言）。
  - [ ] 客户端断开：连接中断后上游取消、消息 `CANCELLED`，无悬挂线程（测试断言）。
  - [ ] 流内错误：上游 401/超时/中断时只收到 `error`（`retryable` 正确），消息 `FAILED`，不出现 `done`。
  - [ ] `requestId` 重复使用返回 409 `COMMON_CONFLICT`；`sessionId` 为空时自动建会话且标题为问题前 30 字。
  - [ ] 供应商/模型禁用或无凭据分别返回 `AI_PROVIDER_DISABLED`/`CONFIG_KEY_UNAVAILABLE`。
  - [ ] `stream=false` 返回 `{message:{...}}` 普通 JSON，消息状态 `COMPLETED`。
  - [ ] 用量：真实 usage 记录 `usage_estimated=0`；无 usage 时按字符估算且 `usage_estimated=1`。
- **测试用例**：
  - `UT-SSE-001` — SSE 格式化：事件名/data JSON/多行/心跳/结束语义。
  - `UT-SSE-002` — 请求校验与错误映射（requestId 重复、供应商禁用、无凭据、参数缺失）。
  - `UT-SSE-003` — 用量记录与 `usage_estimated` 判定。
  - `IT-SSE-001` — 桩上游全链路：事件序列 + 消息/日志落库 + 非流式模式。
  - `IT-SSE-002` — cancel 端点：`done(cancelled)`、消息 `CANCELLED`、上游关闭。
  - `IT-SSE-003` — 客户端断开与流内错误：状态 `CANCELLED/FAILED`、无悬挂、无 `done`。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 24」）

---

### TASK-028 AI 适配器与 SSE 服务端集成测试（HttpServer 桩）

> Sprint 1 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-028
- **任务名称**：AI 适配器与 SSE 服务端集成测试（HttpServer 桩）
- **需求描述**：建立可复用的 AI 上游测试桩（JDK `com.sun.net.httpserver.HttpServer`，不引入 mockwebserver），覆盖三协议流式/错误/超时/取消场景，形成 Sprint 1 的集成测试矩阵，作为 M1 的验证证据。对应 FR-008/FR-012、基线 §2.2/§8。
- **技术实现**：
  - `src/test/java/.../support/AiUpstreamStub`：可配置场景（正常流、reasoning、usage 缺失、401、429+Retry-After、500、首包超时、流中断、非法 JSON）；支持按路径路由（`/chat/completions`、`/v1/messages`、`/models`、`/v1/models`、`:streamGenerateContent`）；记录收到的请求头/请求体供断言；可模拟慢速分片与连接断开。
  - 测试矩阵：三协议 × {正常流、错误、超时、取消}；SSE 服务端 × {正常、cancel、客户端断开、非流式}；探针 × {模型列表可用/不可用}。
  - 测试稳定性：不依赖外网/真实 Key；端口随机（`HttpServer` 绑定 0 端口）；超时类用例使用压缩后的超时参数（测试 profile 覆盖 `AppProperties`），避免测试挂起。
  - 将测试分组标记（`@Tag("integration")`），供 `npm run test:server` 全量执行与 CI 选择性执行。
- **前置依赖**：TASK-023、TASK-027
- **修改文件**：
  - `apps/server/src/test/java/com/interviewcopilot/support/AiUpstreamStub.java`（新增）
  - `apps/server/src/test/java/com/interviewcopilot/ai/AdapterIntegrationTest.java`（新增）
  - `apps/server/src/test/java/com/interviewcopilot/chat/SseIntegrationTest.java`（新增）
  - `apps/server/src/test/resources/application-test.yml`（新增/修改：超时压缩、随机端口）
- **验收标准**：
  - [ ] 三协议正常流用例全部通过，事件归一化结果一致（文本拼接、usage、finishReason）。
  - [ ] 错误矩阵（401/429/500/非法 JSON）全部按基线错误码断言通过。
  - [ ] 超时矩阵（首包超时/流空闲超时）在压缩超时配置下 ≤5 s 内断言失败并映射 `AI_PROVIDER_TIMEOUT`。
  - [ ] 取消矩阵（API 取消/客户端断开）通过，且测试进程无悬挂线程（`Thread.activeCount` 或任务超时断言）。
  - [ ] 探针矩阵（模型列表可用/不可用）通过。
  - [ ] 测试套件在无外网环境下稳定通过 ≥5 次（无 flaky）；执行时间在 CI 可接受范围（≤5 min）。
  - [ ] `npm run test:server` 输出通过/失败数量并包含本任务用例；测试报告作为 M1 证据附在任务报告。
- **测试用例**：
  - `IT-AI-004` — 三协议适配器集成矩阵（正常/错误/超时）。
  - `IT-AI-005` — SSE 服务端集成矩阵（全链路/取消/断开/非流式/探针）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 25」）

## 7. Sprint 2 任务详表（TASK-029–TASK-042）

**Sprint 目标（基线 §12，逐字）**：问答 UI、Markdown/复制、历史会话、错误处理、单测/E2E 覆盖。

**Sprint 2 出口标准**：

1. 主窗口完成"选择模型 → 提问 → 流式渲染（Markdown/代码高亮）→ 复制 → 历史回看"闭环；首字与渲染体验符合基线 §10。
2. 历史会话搜索/置顶/归档/改名/删除/清空全部可用且持久化；消息增量加载与自动滚动正确。
3. 错误处理统一：所有 API/SSE 错误显示中文提示 + 错误码 + 重试入口；流错误保留已生成内容。
4. 前端单元测试与组件测试建立并通过；Playwright E2E 关键链路（启动→问答→历史→退出）在套件中稳定运行。
5. 后端覆盖率与 lint 门禁接入 `npm run verify`（阈值以 TEST-PLAN.md 为准）。

**内部实现顺序（依赖链）**：TASK-029 → TASK-030 → TASK-031/032/035/036/037 → TASK-033 → TASK-034 → TASK-038 → TASK-039 → TASK-040/041 → TASK-042。TASK-029 依赖 TASK-027（SSE 契约冻结）；UI 任务均以 `packages/shared/src/api.ts` 中的 DTO 为契约，不依赖后端代码细节。

---

### TASK-029 前端 HTTP 客户端与 SSE 解析器

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-029
- **任务名称**：前端 HTTP 客户端与 SSE 解析器
- **需求描述**：实现渲染进程统一 HTTP 客户端（从 preload 获取 `apiBase`/token、注入 `X-ICP-Token`、统一解析响应信封为 `ApiError`）与基于 `fetch + ReadableStream` 的 SSE 解析器（ADR-007，支持 POST、自定义头、AbortController）。对应 FR-012、基线 §7.3/§10、ADR-007。
- **技术实现**：
  - `src/services/http.ts`：`getEndpoint()` 调 `window.icp.backend.getEndpoint()`（缓存并在 backend 状态变化时刷新）；`request<T>(path, init)` 注入 `X-ICP-Token`/`Content-Type`；解析 `{success,data,traceId}`，`success=false` 时抛 `ApiError(code,message,details,traceId)`；网络错误/超时映射为本地错误码（如 `COMMON_NETWORK_ERROR`，需与 TEST-PLAN 文案映射一致）；支持 `AbortSignal`。
  - `src/services/sse-parser.ts`：`postSse(path, body, handlers, signal)`：`fetch` POST + `Accept: text/event-stream`；`TextDecoder(stream)` 增量解码；按空行分帧，解析 `event:`/`data:`（支持多行 data 拼接）；忽略 `:` 注释心跳与空事件；`data` 为 JSON 时解析为对象；`AbortController.abort()` 触发清理并回调 `onAbort`；非 2xx 时读取 JSON 错误体并抛 `ApiError`。
  - 错误/结束语义：`done`/`error` 事件后停止读取；`error` 事件不得被吞掉；解析异常回调 `onError`，不产生未处理 Promise rejection。
  - 类型：事件负载类型来自 `packages/shared/src/api.ts`（start/delta/reasoning/usage/done/error），与服务端逐字段一致。
- **前置依赖**：TASK-010、TASK-027
- **修改文件**：
  - `apps/desktop/src/services/http.ts`（新增）
  - `apps/desktop/src/services/sse-parser.ts`（新增）
  - `packages/shared/src/api.ts`（修改：SSE 事件类型/错误结构补全，与服务端契约对齐）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `http.request` 对成功响应返回 `data`；对 `success=false` 抛出含 `code/message/details/traceId` 的 `ApiError`；对网络错误/超时给出可读错误。
  - [ ] 所有请求自动携带 `X-ICP-Token`（通过 mock `window.icp` 断言），未就绪时等待/报错行为明确。
  - [ ] SSE 解析器正确处理：单帧多 `data:` 行、心跳注释、跨 chunk 拆分（含 UTF-8 多字节字符被切断）、连续空行、JSON data。
  - [ ] `start/delta/reasoning/usage/done/error` 六类事件均被正确回调，字段类型与 `packages/shared/src/api.ts` 一致。
  - [ ] `AbortController` 取消后：fetch 请求中止、不再回调任何事件、`onAbort` 触发一次；无内存泄漏（移除监听）。
  - [ ] 非 2xx 响应（携带统一错误体）解析为 `ApiError` 并回调 `onError`，不吞错。
  - [ ] 单元测试覆盖以上分支且全部通过；lint/tsc 0 error。
- **测试用例**：
  - `UT-HTTP-001` — 响应信封解析、`ApiError` 构造、token 注入。
  - `UT-HTTP-002` — SSE 分帧/多行 data/心跳/跨 chunk/UTF-8 边界。
  - `UT-HTTP-003` — Abort 取消语义与非 2xx 错误路径。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 26」）

---

### TASK-030 流式问答状态机与问答页主界面（useSseChat/ChatView）

> Sprint 2 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-030
- **任务名称**：流式问答状态机与问答页主界面（useSseChat/ChatView）
- **需求描述**：实现 `useSseChat` 流式问答状态机（发送、流式增量、停止、错误、重试）与 `ChatView` 主界面（消息流 + 输入区 + 发送/停止按钮 + 授权提示条），完成"提问→流式回答"的前端闭环。对应 FR-011/FR-012、基线 §10、PRD §2.1。
- **技术实现**：
  - `src/composables/useSseChat.ts`：状态 `messages`、`isStreaming`、`currentRequestId`、`error`；`send(question)`：无会话时按服务端自动建会话或先建会话（与 TASK-039 约定）；调用 `sse-parser` 并分发事件（delta 追加到 assistant 消息、reasoning 单独存、usage/done 更新状态）；**批量 flush**：按 50 ms 或累计 24 字符批量写入响应式变量（基线 §10）；`cancel()` 调 `POST /chat/requests/{requestId}/cancel` 并停止读取；`error` 保留已生成内容并暴露重试入口。
  - `src/views/ChatView.vue`：会话消息列表、用户/助手消息气泡（Markdown 渲染在 TASK-031 接入）、输入框（Enter 发送、Shift+Enter 换行、发送中禁用/显示停止）、空态（无会话/无供应商引导，供应商引导细节在 TASK-055）、授权提示条（首次进入问答页展示一次、可关闭、仅会话内 UI 状态，不新增持久化键）。
  - `src/stores/session.ts`：当前会话、消息列表、发送/取消 action 与加载态；与 TASK-026 端点对接。
  - 流式过程中的 UI 状态：`PENDING/STREAMING/COMPLETED/FAILED/CANCELLED` 与后端状态映射；停止后显示"已停止"标记。
- **前置依赖**：TASK-029
- **修改文件**：
  - `apps/desktop/src/composables/useSseChat.ts`（新增）
  - `apps/desktop/src/views/ChatView.vue`（修改：主界面）
  - `apps/desktop/src/stores/session.ts`（修改：会话/消息状态与 action）
  - `apps/desktop/src/components/chat/{MessageList,MessageItem,ChatInput}.vue`（新增）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 在已配置测试供应商的环境输入问题后，流式回答逐字（批量）出现，首字可在 3 s 内（本地桩/真实环境）显示；发送中"发送"变为"停止"。
  - [ ] 点击停止后流中断、消息标记"已停止"、已生成内容保留；取消接口被调用一次（断言）。
  - [ ] 流式错误时：保留已生成内容、显示错误提示（错误码+文案+重试），重试后产生新请求。
  - [ ] 批量 flush 生效：高频 delta 不导致每个字符一次渲染（单测断言 flush 次数 ≤ 阈值或 24 字符规则）。
  - [ ] 输入区：Enter 发送、Shift+Enter 换行、空消息不可发送、流式期间不可重复发送。
  - [ ] 授权提示条首次进入显示一次，可关闭，切换页面/重进不重复提示（会话内状态）；文案包含"需获得面试方/考试方明确授权"与产品红线摘要。
  - [ ] 消息状态与后端一致（`STREAMING→COMPLETED`/`CANCELLED`/`FAILED`）。
- **测试用例**：
  - `UT-CHAT-001` — `useSseChat` 状态机：事件分发、状态迁移、取消、错误保留内容。
  - `UT-CHAT-002` — 批量 flush 规则（50 ms/24 字符）与输入区禁用逻辑。
  - `E2E-CHAT-001` — 提问→流式回答显示→停止（TASK-042 前手工，其后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 27」）

---

### TASK-031 Markdown 渲染、代码高亮与 XSS 清洗

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-031
- **任务名称**：Markdown 渲染、代码高亮与 XSS 清洗
- **需求描述**：实现 `useMarkdown` 与 `MarkdownRenderer`：markdown-it 15 渲染、highlight.js 代码高亮、DOMPurify 清洗后 `v-html`；Markdown 图片默认转链接（不渲染远程图片）；增量渲染节流 80 ms。对应 FR-016、基线 §9.6/§10。
- **技术实现**：
  - `src/composables/useMarkdown.ts`：创建 markdown-it 实例（`html:false`、`linkify:true`、`breaks:true`，按 AI-INTEGRATION/需求定稿）；`highlight` 使用 highlight.js（`highlightAuto` 或按语言，限制常用语言包以控体积）；渲染结果经 `DOMPurify.sanitize`（白名单：不放行 `img` 远程 src、`script`、`iframe`、事件属性）。
  - 图片策略：Markdown 图片语法默认渲染为可点击链接（不发起远程请求）；如需本地/内联图片另行评估（V0.1 不做）。
  - 外链：所有 `<a>` 统一 `target` 语义由主进程 `shell.openExternal` 处理（TASK-052 联调），渲染层禁止 `javascript:`/`data:` 链接。
  - 增量渲染：流式内容按 80 ms 节流重新渲染（基线 §10）；避免每次 delta 全量重排；渲染失败回退纯文本。
  - `src/components/chat/MarkdownRenderer.vue`：props `content`；代码块带复制按钮（复制逻辑在 TASK-032 接入）；样式与主题 tokens 对齐。
- **前置依赖**：TASK-030
- **修改文件**：
  - `apps/desktop/src/composables/useMarkdown.ts`（新增）
  - `apps/desktop/src/components/chat/MarkdownRenderer.vue`（新增）
  - `apps/desktop/src/components/chat/MessageItem.vue`（修改：接入 Markdown）
  - `apps/desktop/src/styles/tailwind.css`（修改：代码高亮/排版样式）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 标准 Markdown（标题/列表/表格/引用/链接/代码块）渲染正确，代码块有语法高亮且样式与主题一致。
  - [ ] XSS 用例全部被清洗：`<script>`、`<img onerror>`、`<iframe>`、`javascript:` 链接、事件属性注入后 DOM 中不残留可执行内容。
  - [ ] Markdown 图片默认渲染为链接，页面加载时无远程图片请求（DevTools Network 断言）。
  - [ ] 流式增量渲染：80 ms 节流生效（单测断言渲染次数），长回答滚动不卡顿（手工/性能冒烟）。
  - [ ] 渲染失败（异常输入/超长内容）回退纯文本且不崩溃。
  - [ ] 单测覆盖 sanitize/图片/链接/代码高亮分支；lint/tsc 0 error。
- **测试用例**：
  - `UT-MD-001` — markdown-it 渲染 + DOMPurify 清洗（XSS 载荷矩阵）。
  - `UT-MD-002` — 图片转链接、危险链接过滤、代码高亮语言分支、80 ms 节流。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 28」）

---

### TASK-032 答案复制（主/降级通道）与操作反馈

> Sprint 2 ｜ 预估 0.5d ｜ 优先级 P1

- **任务 ID**：TASK-032
- **任务名称**：答案复制（主/降级通道）与操作反馈
- **需求描述**：实现答案复制：优先 `window.icp.clipboard.writeText`（Electron clipboard），失败降级 `navigator.clipboard`；消息与代码块提供复制按钮并给出"已复制"反馈。对应 FR-017、基线 §5/§10。
- **技术实现**：
  - 主进程 `electron/main/ipc/clipboard.ts`：`icp:clipboard:write-text` handler（`clipboard.writeText`），返回 `{ok:true|false}`；`electron/main/ipc/index.ts` 注册。
  - 渲染层 `src/services/clipboard.ts`：`copyText(text)` 主通道 → 校验返回；失败/异常降级 `navigator.clipboard.writeText`；再失败返回 `{ok:false}` 并提示"复制失败，请手动选择文本"。
  - UI：assistant 消息底部"复制"按钮、代码块右上"复制代码"按钮；成功后 2 s 内按钮态"已复制"；失败提示中文错误。
  - 复制内容：消息正文（纯 Markdown 原文或渲染文本按需求定稿，任务报告记录），不含 UI 标记；不复制 reasoning 内容。
- **前置依赖**：TASK-030
- **修改文件**：
  - `apps/desktop/electron/main/ipc/clipboard.ts`（新增）
  - `apps/desktop/electron/main/ipc/index.ts`（修改：注册 clipboard handler）
  - `apps/desktop/src/services/clipboard.ts`（新增）
  - `apps/desktop/src/components/chat/{MessageItem,MarkdownRenderer}.vue`（修改：复制按钮）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 点击消息"复制"后系统剪贴板内容与消息正文一致（手工 + 单测 mock 断言）；按钮显示"已复制"并在 2 s 后复原。
  - [ ] 主通道失败（mock 抛错/返回 false）时自动降级 `navigator.clipboard` 且仍成功复制。
  - [ ] 两通道均失败时显示中文失败提示，不静默失败、不抛未捕获异常。
  - [ ] 代码块复制仅复制代码内容（不含语言标签/行号）。
  - [ ] 复制不包含 reasoning 文本；复制过程不写日志中的内容（隐私）。
- **测试用例**：
  - `UT-COPY-001` — 主通道/降级通道/双失败分支与反馈状态机。
  - `E2E-CHAT-002` — 真实 Electron 中复制答案到剪贴板并校验内容。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 29」）

---

### TASK-033 历史会话列表与搜索

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-033
- **任务名称**：历史会话列表与搜索
- **需求描述**：实现 `HistoryView`：分页会话列表（标题/时间/消息数/置顶标记）、关键词搜索（防抖）、归档过滤、点击打开会话并载入消息。对应 FR-015、基线 §7.1、API.md §5.6.2。
- **技术实现**：
  - `src/views/HistoryView.vue`：列表项（标题、最后消息时间、message_count、置顶/归档标记）；分页或滚动加载（按 API 分页 `page/size`）；搜索框 300 ms 防抖调 `GET /chat/sessions?keyword=`；`archived` 切换（未归档/已归档）。
  - 打开会话：写入 `stores/session.ts` 当前会话并跳转 `/`（带 sessionId 或 store 传递）；打开时调用 `GET /chat/sessions/{id}/messages` 载入（增量加载细节在 TASK-035）。
  - 状态：加载态（骨架/`el-skeleton`）、空态（"暂无历史会话"+去提问按钮）、错误态（错误码+重试）。
  - 与 TASK-034 的边界：本任务只做"列表/搜索/打开"，置顶/归档/改名/删除/清空操作在 TASK-034。
- **前置依赖**：TASK-026、TASK-030
- **修改文件**：
  - `apps/desktop/src/views/HistoryView.vue`（修改：列表与搜索）
  - `apps/desktop/src/components/history/SessionList.vue`、`SessionListItem.vue`（新增）
  - `apps/desktop/src/stores/session.ts`（修改：历史列表/搜索/分页 action）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 历史页展示会话列表，按 `last_message_at DESC` 排序，置顶会话在前；字段与 API 一致（标题/时间/消息数）。
  - [ ] 搜索输入 300 ms 防抖后请求一次（mock 断言请求次数），结果按关键词过滤；清空搜索恢复全量。
  - [ ] 归档过滤切换正确（未归档/已归档），分页加载无重复/遗漏（翻页断言）。
  - [ ] 点击会话打开问答页并载入该会话消息；无会话时显示空态并可跳转提问。
  - [ ] 加载态/空态/错误态三态齐全；错误态含中文提示+错误码+重试。
  - [ ] 搜索关键词含 `%`/`_` 时后端转义、前端不报错（联调）。
- **测试用例**：
  - `UT-HIST-001` — 列表排序/防抖/归档过滤/分页合并逻辑（store 层）。
  - `E2E-HIST-001` — 历史列表→搜索→打开会话并看到消息（TASK-042 后自动化，之前手工）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 30」）

---

### TASK-034 会话置顶/归档/改名/删除/清空

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-034
- **任务名称**：会话置顶/归档/改名/删除/清空
- **需求描述**：实现会话管理操作：置顶/取消置顶、归档/取消归档、改名、删除（级联消息）、清空消息；所有破坏性操作二次确认并即时反映列表。对应 FR-015、基线 §10（关键操作有确认）。
- **技术实现**：
  - `stores/session.ts` 增加 `pin/archive/rename/remove/clearMessages` action，分别调 `PATCH /chat/sessions/{id}`、`DELETE /chat/sessions/{id}`、`DELETE /chat/sessions/{id}/messages`。
  - UI：列表项悬浮操作菜单（置顶/归档/改名/删除）与问答页头部操作；改名使用 `ElMessageBox.prompt`（校验非空、≤100 字）；删除/清空使用二次确认（含影响说明"将删除全部消息，不可恢复"）。
  - 反馈：成功 toast、失败显示统一错误；操作后列表/当前会话状态同步刷新；删除当前会话后跳转 `/` 或空会话。
  - 冲突处理：并发修改（409/404）给出可读提示并刷新数据。
- **前置依赖**：TASK-033
- **修改文件**：
  - `apps/desktop/src/views/HistoryView.vue`（修改：操作菜单）
  - `apps/desktop/src/components/history/SessionActions.vue`（新增）
  - `apps/desktop/src/views/ChatView.vue`（修改：头部操作）
  - `apps/desktop/src/stores/session.ts`（修改：管理 action）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 置顶/取消置顶生效并在列表排序中体现；状态持久化（重启后保持）。
  - [ ] 归档后会话从默认列表消失、在归档过滤中可见；取消归档恢复。
  - [ ] 改名成功且列表/标题同步；空标题或超长标题被拒绝并提示。
  - [ ] 删除会话需二次确认，确认后会话与其消息删除、列表刷新；取消确认不产生请求。
  - [ ] 清空消息需二次确认，确认后当前会话消息清空且 `message_count=0`。
  - [ ] 操作失败（404/409/网络错误）显示中文提示与错误码，不出现 UI 假成功（乐观更新需回滚）。
- **测试用例**：
  - `UT-HIST-002` — 置顶/归档/改名/删除/清空 action 与确认流/失败回滚（store + 组件）。
  - `E2E-HIST-002` — 改名→置顶→归档→删除全链路持久化（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 31」）

---

### TASK-035 消息增量加载、自动滚动与"回到底部"

> Sprint 2 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-035
- **任务名称**：消息增量加载、自动滚动与"回到底部"
- **需求描述**：打开历史会话时按 `afterSeq` 增量加载消息；流式输出时自动滚动到底部，用户上滚时暂停自动滚动并显示"回到底部"按钮。对应 FR-011、基线 §10。
- **技术实现**：
  - `src/composables/useAutoScroll.ts`：监听滚动容器；距底部阈值（如 48 px）内自动跟随；用户上滚超过阈值 → `autoScroll=false` 并显示"回到底部"浮动按钮；点击回到底部恢复跟随；切换会话重置。
  - 增量加载：`GET /chat/sessions/{id}/messages?afterSeq=<lastSeq>`，合并去重；首屏加载最近 N 条（按 API 默认分页/`afterSeq` 语义）；加载中显示顶部 loading。
  - 与 TASK-030 的流式追加协同：flush 后仅当 `autoScroll` 时滚到底；渲染完成后校正一次滚动高度。
  - 无消息/加载失败三态。
- **前置依赖**：TASK-030
- **修改文件**：
  - `apps/desktop/src/composables/useAutoScroll.ts`（新增）
  - `apps/desktop/src/components/chat/MessageList.vue`（修改：滚动与增量加载）
  - `apps/desktop/src/stores/session.ts`（修改：消息增量加载 action）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 打开含 20+ 消息的会话，首屏加载最近消息，滚动位置在底部。
  - [ ] 流式输出时视图自动跟随到底部；用户上滚后停止跟随并出现"回到底部"按钮，点击后恢复跟随。
  - [ ] `afterSeq` 增量加载不产生重复消息、不丢消息（合并断言）；到顶加载更多时保留滚动位置。
  - [ ] 切换会话时滚动状态与"回到底部"按钮重置。
  - [ ] 长消息（>5000 字）渲染后滚动定位正确；无消息时显示空态。
- **测试用例**：
  - `UT-CHAT-003` — 自动滚动暂停/恢复判定、`afterSeq` 合并去重。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 32」）

---

### TASK-036 统一错误处理与中文文案映射

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-036
- **任务名称**：统一错误处理与中文文案映射
- **需求描述**：建立 `ApiError` 与错误码 → 中文文案映射（覆盖基线 §7.4 全部错误码），统一错误展示组件（inline/toast/整页），上游错误显示"供应商/错误码/重试"三要素，流错误保留已生成内容。对应 FR-011/FR-012、基线 §10、API.md §3。
- **技术实现**：
  - `packages/shared/src/constants.ts`：`ERROR_CODE_MESSAGES` 映射（错误码 → 中文用户文案 + 建议动作），覆盖基线 §7.4 全部枚举；未登记错误码回退"未知错误（code）"并记录。
  - `apps/desktop/src/types/error.ts`：`ApiError` 类（code/message/details/traceId/retryable）+ `fromResponse` 工厂；`src/composables/useErrorHandler.ts`：`present(error, context)` 选择展示方式（表单内联/全局 toast/会话内错误条）。
  - 展示组件 `components/common/ErrorNotice.vue`：文案 + 错误码 + traceId（可折叠）+ 重试按钮 + "打开日志目录"（调用 IPC，入口在 TASK-050 完善）；流式错误保留已生成内容并在消息尾部显示错误条。
  - 全局兜底：`app.config.errorHandler`、`unhandledrejection` 监听 → 统一记录并提示；主进程 IPC 错误（`{ok:false,code}`）同样映射。
  - 不把上游原始报文/Key 展示给用户（服务端已脱敏，前端再兜底过滤）。
- **前置依赖**：TASK-029、TASK-026
- **修改文件**：
  - `packages/shared/src/constants.ts`（修改：错误码文案表）
  - `apps/desktop/src/types/error.ts`（新增）
  - `apps/desktop/src/composables/useErrorHandler.ts`（新增）
  - `apps/desktop/src/components/common/ErrorNotice.vue`（新增）
  - `apps/desktop/src/main.ts`（修改：全局错误兜底注册）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 错误码文案表覆盖基线 §7.4 全部枚举（脚本断言数量与 code 集合一致），无遗漏/无自造错误码。
  - [ ] 触发 400/401/404/409/429/500/超时/网络错误时均显示中文文案 + 错误码 + 重试入口（逐类用例）。
  - [ ] 上游错误展示含"供应商/错误码/重试"三要素；不显示原始报文与 Key。
  - [ ] 流式 `error` 事件后已生成内容保留，消息尾部错误条可重试；重试生成新的 `requestId`。
  - [ ] 全局未捕获异常/未处理 Promise rejection 被记录并提示，不白屏。
  - [ ] traceId 可查看（折叠区），便于用户报障。
- **测试用例**：
  - `UT-ERR-001` — 错误码文案表完整性与 `ApiError` 构造/回退。
  - `UT-ERR-002` — 流式错误保留内容、重试入口、全局兜底分支。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 33」）

---

### TASK-037 设置页与设置读写 UI

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-037
- **任务名称**：设置页与设置读写 UI
- **需求描述**：实现 `SettingsView`：读取/保存 `GET/PUT /settings`，提供对话上下文条数、自动标题、隐私开关（提示词内容日志）、数据目录/日志目录/版本信息展示（目录打开入口在 TASK-050 完善）、快捷键与主题分区占位（TASK-046/048 接入）。对应 FR-009、基线 §6.2/§10、API.md §5.2。
- **技术实现**：
  - `src/stores/settings.ts`：加载全量设置、按 key 读写、乐观更新+失败回滚、脏值标记。
  - `SettingsView.vue`：分区表单（Element Plus）——通用（主题占位/语言只读 zh-CN）、对话（`chat.contextMessageLimit`、`chat.autoTitle`）、隐私（`privacy.logPromptContent`）、悬浮窗（透明度/置顶占位，TASK-050 接入）、快捷键（TASK-046 接入）、关于信息（版本/数据目录/日志目录/凭据后端状态占位）。
  - 校验：与后端 TASK-025 规则一致（前端先校验减少往返）；保存按钮点击后 `PUT /settings {items}`，成功 toast、失败 ErrorNotice。
  - 未保存离开提示（可选，若实现需单测）。
- **前置依赖**：TASK-025、TASK-010
- **修改文件**：
  - `apps/desktop/src/views/SettingsView.vue`（修改：表单）
  - `apps/desktop/src/stores/settings.ts`（修改：加载/保存/回滚）
  - `apps/desktop/src/components/settings/*.vue`（新增：分区表单组件）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 打开设置页加载后端设置值并正确回显（12 个默认键中已暴露项）。
  - [ ] 修改并保存后 `PUT /settings` 只提交变更键；成功提示；重启应用后值保持。
  - [ ] 非法值（如 contextMessageLimit=0、opacity=0.5）前端阻止提交并提示，与后端校验一致。
  - [ ] 保存失败（模拟 400/网络错误）时表单回滚到保存前值并显示错误码+重试。
  - [ ] 隐私开关文案明确说明"开启后可能在日志中包含提示词内容"的后果，默认关闭。
  - [ ] 数据目录/日志目录与版本号展示正确（路径来自主进程信息，版本 0.1.0）。
  - [ ] 语言项固定 `zh-CN` 只读（V0.1 无多语言 UI）。
- **测试用例**：
  - `UT-SET-003` — 设置 store 加载/合并/乐观更新回滚、前端校验规则。
  - `E2E-SET-001` — 设置修改→保存→重启保持（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 34」）

---

### TASK-038 模型选择器与默认模型联动

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-038
- **任务名称**：模型选择器与默认模型联动
- **需求描述**：实现问答页模型选择器：`GET /models?enabledOnly=true` 聚合模型按供应商分组，读取 `ai.defaultProviderId`/`ai.defaultModelKey` 作为默认，会话内选择写入会话，无可用模型时引导配置。对应 FR-009/FR-011、基线 §6.2/§7.1、API.md §5.4.3。
- **技术实现**：
  - `components/chat/ModelSelector.vue`：下拉（Element Plus `el-select` + 分组）展示"供应商 / 模型显示名"；禁用模型不展示；无供应商/无模型时显示"去配置供应商"入口（跳 `/providers`）。
  - 默认值：优先当前会话的 `providerId/modelKey`；无则读 `ai.defaultProviderId/ai.defaultModelKey`；均无效时取第一个可用模型并提示（不静默改设置）。
  - 变更：选择后更新会话（`PATCH /chat/sessions/{id}` 或在下次请求携带）；新会话使用默认模型。
  - 数据：`stores/provider.ts` 增加聚合模型加载与缓存；加载失败显示错误态与重试。
  - 与发送联动：`POST /chat/completions` 必带 `providerId/modelKey`（TASK-027 契约），未选择时阻止发送并提示。
- **前置依赖**：TASK-030、TASK-018
- **修改文件**：
  - `apps/desktop/src/components/chat/ModelSelector.vue`（新增）
  - `apps/desktop/src/views/ChatView.vue`（修改：接入选择器）
  - `apps/desktop/src/stores/provider.ts`（修改：聚合模型加载/缓存）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 模型下拉按供应商分组展示启用模型；禁用模型/禁用供应商的模型不出现。
  - [ ] 默认模型取 `ai.defaultProviderId/ai.defaultModelKey`；无默认时取第一个可用模型并有"未设置默认"提示。
  - [ ] 选择模型后提问，请求体 `providerId/modelKey` 与选择一致（mock/联调断言）；新会话沿用默认模型。
  - [ ] 无可用模型时发送被阻止并显示"去配置供应商"引导，点击跳转 `/providers`。
  - [ ] 聚合模型接口失败时显示错误态+重试，不清空已选模型。
  - [ ] 切换模型不影响历史消息的 `providerId/modelKey` 记录（历史准确）。
- **测试用例**：
  - `UT-CHAT-004` — 分组/过滤/默认值选择/无模型引导逻辑。
  - `E2E-CHAT-003` — 切换模型后提问并校验请求参数（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 35」）

---

### TASK-039 会话自动标题与会话创建流程

> Sprint 2 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-039
- **任务名称**：会话自动标题与会话创建流程
- **需求描述**：实现"新建对话"流程与自动标题：新建时创建空会话（默认标题"新对话"）或首问自动建会话；`chat.autoTitle=true` 时用首条问题前 30 字作为标题；标题长度/空值处理稳定。对应 FR-011/FR-015、基线 §6.2/§7.2。
- **技术实现**：
  - `stores/session.ts`：`createSession()` 调 `POST /chat/sessions`（title 缺省时后端默认）；`newChat()` 清空当前会话并进入空态；发送首问后若 `chat.autoTitle=true` 且当前标题为默认值 → `PATCH /chat/sessions/{id}` 设置标题为问题前 30 字符（去换行、去首尾空白）；若服务端已自动建会话（`sessionId=null` 路径，TASK-027），则不重复 PATCH。
  - 标题规则：取首条用户消息纯文本（去 Markdown 标记可选），截断 30 字符（按字符而非字节，避免截断 emoji/代理对时出现乱码）；空/全空白问题用"新对话"。
  - 标题冲突：用户手动改名后不再自动覆盖（记录 `titleManuallyEdited` UI 状态，不新增持久化字段）。
  - 与历史页联动：新会话出现在历史列表顶部（`last_message_at`）。
- **前置依赖**：TASK-030、TASK-026
- **修改文件**：
  - `apps/desktop/src/stores/session.ts`（修改：创建/新建/自动标题）
  - `apps/desktop/src/views/ChatView.vue`（修改：新建对话入口）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 点击"新建对话"进入空会话，发送首条问题后会话出现在历史列表且标题为问题前 30 字（`chat.autoTitle=true`）。
  - [ ] `chat.autoTitle=false` 时标题保持默认"新对话"，不被自动改写。
  - [ ] 首问超过 30 字符/含 emoji/含换行时标题截断正确且无乱码。
  - [ ] 用户手动改名后，后续提问不再覆盖自定义标题。
  - [ ] 空问题/仅空白不可发送，不产生空会话（或按规则清理）。
  - [ ] `sessionId=null` 自动建会话路径不产生重复会话/重复 PATCH。
- **测试用例**：
  - `UT-SESS-003` — 自动标题截断规则（长度/emoji/换行/空白）、默认标题、手动改名保护。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 36」）

---

### TASK-040 前端单元测试与覆盖率门禁

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-040
- **任务名称**：前端单元测试与覆盖率门禁
- **需求描述**：补齐渲染进程关键模块（stores/services/composables/types）的单元测试，配置 Vitest 5.1.2 覆盖率报告与门槛，并把前端/后端覆盖率门禁接入 `npm run verify`（后端 jacoco 0.8.16）。对应 FR-001/FR-011、基线 §11、TEST-PLAN.md 覆盖率章节。
- **技术实现**：
  - `vitest.config.ts`：`environment: 'jsdom'`；coverage provider（按 vitest 5 支持选择 v8/istanbul，任务报告记录）、`include: ['src/**/*.{ts,vue}']`、`exclude`（入口/类型/自动生成 d.ts）；阈值 `lines/functions/branches/statements` 按 TEST-PLAN.md 设置（未定则 Lead 确认后写入并登记 §13）。
  - 测试补齐：`services/http.ts`、`services/sse-parser.ts`、`services/clipboard.ts`、`stores/*`、`composables/{useSseChat,useMarkdown,useAutoScroll,useErrorHandler}`、`types/error.ts`；mock `window.icp`、`fetch`/`ReadableStream`。
  - 后端 jacoco：`jacoco-maven-plugin` report + `check` 规则（阈值按 TEST-PLAN.md），在 `mvnw verify` 阶段执行；`npm run test:server` 调用 `mvnw test` 时输出覆盖率。
  - 根脚本：`test:desktop` → `vitest run`（CI 不 watch）；`test:server` → `mvnw test`；`test` → 两者串行；`verify` 增加覆盖率门禁步骤。
- **前置依赖**：TASK-030、TASK-031、TASK-033、TASK-036
- **修改文件**：
  - `apps/desktop/vitest.config.ts`（修改：coverage 配置）
  - `apps/desktop/src/**/__tests__/*.spec.ts`（新增，覆盖上述模块）
  - `apps/server/pom.xml`（修改：jacoco `check` 规则）
  - `package.json`（修改：test 系列脚本）
  - `scripts/verify.ps1`（修改：接入覆盖率门禁步骤）
- **验收标准**：
  - [ ] `npm run test:desktop` 输出前端用例通过/失败数与覆盖率摘要；无明显未覆盖的核心模块（覆盖率不低于 TEST-PLAN.md 门槛）。
  - [ ] `npm run test:server` 输出后端用例结果与 JaCoCo 覆盖率；`mvnw verify` 在覆盖率不达标时失败并以非 0 退出。
  - [ ] 覆盖率低于门槛时 `npm run verify` 失败，错误信息指出哪个指标/阈值未达标。
  - [ ] 测试不依赖真实网络/真实 Key（mock 到位），连续执行 3 次结果稳定。
  - [ ] 前后端测试均可被根脚本调用并输出通过/失败数量（基线 FR-001 验收）。
  - [ ] 覆盖率报告产物（HTML/XML）输出到 gitignore 目录，不提交仓库。
- **测试用例**：
  - `UT-COV-001` — 前端覆盖率门禁：低于阈值时脚本失败、达到阈值时通过。
  - `IT-COV-001` — 后端 jacoco check 门禁生效（人为降低覆盖或调高阈值验证失败路径）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 37」）

---

### TASK-041 前端关键组件测试（空态/错误态/交互）

> Sprint 2 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-041
- **任务名称**：前端关键组件测试（空态/错误态/交互）
- **需求描述**：用 `@vue/test-utils` 2.6.0 + jsdom 对关键组件做行为级测试：`ChatView`/`MessageItem`/`MarkdownRenderer`/`SessionList`/`ModelSelector`/`SettingsForm`/`ErrorNotice`，覆盖加载态、空态、错误态与关键交互。对应 FR-003/FR-011、基线 §10/§11。
- **技术实现**：
  - 测试工具：`mount`/`shallowMount` + 全局 stub（Element Plus 组件、`window.icp`、router）；`flushPromises` 处理异步；事件断言（发送、取消、复制、重试、改名确认）。
  - 用例维度：渲染（props 变化）、交互（点击/输入/确认框）、状态（loading/empty/error）、可访问性（按钮 `aria-label`/禁用态）。
  - 不重复 TASK-040 的纯逻辑单测；组件测试聚焦 DOM 与用户行为。
- **前置依赖**：TASK-030、TASK-031、TASK-033、TASK-038
- **修改文件**：
  - `apps/desktop/src/components/**/__tests__/*.spec.ts`（新增）
  - `apps/desktop/src/views/__tests__/*.spec.ts`（新增）
- **验收标准**：
  - [ ] 7 个关键组件均有测试文件，覆盖空态/错误态/交互三个维度（每个组件至少 3 条用例）。
  - [ ] `ChatView`：发送禁用态、流式停止按钮、错误条重试回调被触发（断言 emit/action）。
  - [ ] `MarkdownRenderer`：渲染内容与 sanitize 结果的 DOM 断言（含 XSS 载荷）。
  - [ ] `SessionList`/`SessionActions`：点击置顶/删除触发确认与 action，取消不触发。
  - [ ] `ModelSelector`：无模型时显示引导、选择后 emit 正确值。
  - [ ] `SettingsForm`/`ErrorNotice`：校验错误提示、错误码与 traceId 展示。
  - [ ] 组件测试全部通过且不产生 Vue warn（控制台断言）；lint/tsc 0 error。
- **测试用例**：
  - `UT-UITEST-001` — 关键组件渲染与交互（发送/停止/复制/重试/选择模型）。
  - `UT-UITEST-002` — 空态/错误态/加载态三态与可访问性属性。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 38」）

---

### TASK-042 Electron E2E 基础设施与关键链路用例（Playwright）

> Sprint 2 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-042
- **任务名称**：Electron E2E 基础设施与关键链路用例（Playwright）
- **需求描述**：搭建 `@playwright/test` 1.65.1 的 Electron E2E 基础设施（启动应用、隔离数据目录、等待后端 READY、清理进程），实现关键链路用例：启动→健康→问答流式→历史→退出（无残留）；提供 `npm run test:e2e` 根脚本（**追加脚本**，不改变基线 §11 的 11 个根脚本集合）。对应 FR-002/FR-007/FR-011、基线 §11、DEVELOPMENT.md §4。环境前提：TASK-014（弱依赖，提供可安装/可启动骨架）。
- **技术实现**：
  - `apps/desktop/e2e/`：`playwright.config.ts`（单 worker/串行、超时、失败截图/trace 到 `test-results/`）；fixture：`_electron.launch({ executablePath, args, env })`，每次用临时 `ICP_DATA_DIR` 与独立用户数据目录，等待 `icp:backend:get-endpoint` 状态 READY；afterAll 关闭应用并断言无残留进程。
  - 用例：启动显示主窗口（E2E-APP-001）；问答链路（配置测试供应商/桩后端或真实后端+桩上游）→ 输入问题 → 断言流式文本出现并可复制（E2E-CHAT-001/002 自动化）；历史页打开会话（E2E-HIST-001/002）；设置保存（E2E-SET-001）；退出无残留、日志落盘（E2E-APP-003）。
  - 环境准备：E2E 前需 `npm run build:server` 与 `electron-vite build`（script `pretest:e2e` 或 CI 步骤）；不依赖外网/真实 Key（使用本地 `HttpServer` 桩或测试 profile 指向桩端口；桩如何注入由任务报告记录）。
  - 稳定性：每个用例独立数据目录；重试 0 或 1（按稳定性定）；不得依赖执行顺序。
  - 根脚本：`test:e2e`（DEVELOPMENT.md 设计补充，本任务落地；属**追加脚本**，不改变基线 §11 的 11 个根脚本集合：`check:env`、`dev`、`build`、`build:server`、`build:jre`、`build:installer`、`test`、`test:server`、`test:desktop`、`lint`、`verify`）与 `verify` 可选步骤（默认不阻塞日常开发，发布前必跑，按 TEST-PLAN 约定）。
  - 流程用例归属：`E2E-REG-*`、`E2E-ACCEPT-*`（TASK-014/063）、`E2E-USER-*`（TASK-062）由本任务落地 Playwright 基础设施（此前手工执行），并在 TEST-PLAN.md §13.4（E2E 执行登记）登记：用例号/所属 TASK/执行方式/前置环境。
- **前置依赖**：TASK-011、TASK-030、TASK-033（环境前提：TASK-014，弱依赖）
- **修改文件**：
  - `apps/desktop/playwright.config.ts`（新增）
  - `apps/desktop/e2e/fixtures/{app.ts,stub-ai.ts}`（新增）
  - `apps/desktop/e2e/specs/{app,chat,history,settings}.spec.ts`（新增）
  - `package.json`（修改：`test:e2e` 脚本）
  - `scripts/verify.ps1`（修改：可选 E2E 步骤）
- **验收标准**：
  - [ ] `npm run test:e2e` 可一键执行（自动准备构建产物或给出明确前置提示），全部用例通过；失败时输出截图/trace 路径。
  - [ ] 启动用例断言：主窗口出现、后端 READY、无远程页面加载；关闭后无残留 `java.exe`/`electron.exe`。
  - [ ] 问答用例：输入问题后流式文本逐步出现，最终完成；停止按钮可中断；复制后剪贴板内容正确（如可用）。
  - [ ] 历史用例：产生会话后进入历史页可见并可打开。
  - [ ] 设置用例：修改设置并保存，重载后保持。
  - [ ] 用例之间数据隔离（独立数据目录），连续执行 ≥3 次稳定通过；总时长可控（记录基线耗时）。
  - [ ] E2E 不依赖真实 AI Key/外网（证据：断网或桩上游下可运行）。
- **测试用例**：
  - `E2E-APP-002` — 启动→健康→问答→历史→退出全链路。
  - `E2E-APP-003` — 退出无残留进程、日志落盘、数据目录生成。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 39」）

## 8. Sprint 3 任务详表（TASK-043–TASK-056）

**Sprint 目标（基线 §12，逐字）**：悬浮窗、快捷键、托盘、主题、供应商 UI、性能与体验优化。

**Sprint 3 出口标准**：

1. 悬浮窗（520×420，可调 380×260–900×720、默认置顶、透明度 0.6–1.0）可显示/隐藏/拖拽/缩放，且不启用 `setContentProtection`、无幽灵模式。
2. 两个默认快捷键可用、可在设置中查看与修改、冲突可见并可回滚；托盘菜单三项可用。
3. 主题 system/light/dark 切换并持久化；供应商与模型管理 UI 完成 CRUD/测试/同步/Key 掩码。
4. 新增/修改功能回归通过（悬浮窗/快捷键/托盘/主题/供应商 UI），性能基线记录在案，无产品红线违规。

**内部实现顺序（依赖链）**：TASK-043 → TASK-044/045/047/051 → TASK-046/048/049 → TASK-050/052/053/054/055 → TASK-056（回归收口）。TASK-049 依赖 Sprint 1 的供应商/模型接口，可与 043–048 并行。

---

### TASK-043 悬浮窗窗口实现（frameless/置顶/尺寸约束/拖拽/隐藏持久化）

> Sprint 3 ｜ 预估 1.5d ｜ 优先级 P1

- **任务 ID**：TASK-043
- **任务名称**：悬浮窗窗口实现（frameless/置顶/尺寸约束/拖拽/隐藏持久化）
- **需求描述**：创建悬浮窗 BrowserWindow：frameless、`alwaysOnTop` 默认开启、尺寸 520×420（范围 380×260–900×720）、可拖拽（CSS `-webkit-app-region: drag`）、关闭即隐藏（不销毁）、几何持久化；实现 `icp:window:toggle-floating`/`open-main` IPC。对应 FR-013、基线 §5、ELECTRON.md 窗口章节。
- **技术实现**：
  - `electron/main/windows/floating-window.ts`：`new BrowserWindow({ frame:false, alwaysOnTop:true, width:520, height:420, minWidth:380, minHeight:260, maxWidth:900, maxHeight:720, show:false, skipTaskbar:false, webPreferences:{sandbox:true,contextIsolation:true,nodeIntegration:false} })`；加载 hash `#/floating`；`close` 事件 `preventDefault` 并 `hide()`（真正退出走应用退出流程）；`show` 时 `setAlwaysOnTop` 与透明度按设置恢复。
  - `icp:window:toggle-floating` 返回 `{visible}`：未创建则创建并显示，已显示则隐藏；`icp:window:open-main` 显示并聚焦主窗口（悬浮窗隐藏或保留按 ELECTRON.md 约定）。
  - 几何持久化：`window-state.json` 增加 `floating` 键（x/y/width/height），越界校正到可见屏幕内；首次使用默认位置（主屏右下偏移）。
  - 拖拽区域由渲染层 CSS 声明（`-webkit-app-region: drag` 的标题区 + 交互元素 `no-drag`），主进程不拦截鼠标。
  - **不启用** `setContentProtection`；窗口标题为产品名 + "AI 辅助"标识（不在标题栏伪装）。
  - 单实例内仅一个悬浮窗；应用退出时先 destroy 悬浮窗。
- **前置依赖**：TASK-011、TASK-010
- **修改文件**：
  - `apps/desktop/electron/main/windows/floating-window.ts`（新增）
  - `apps/desktop/electron/main/index.ts`（修改：创建/生命周期/退出清理）
  - `apps/desktop/electron/main/store/window-state.ts`（修改：floating 几何）
  - `apps/desktop/electron/main/ipc/window.ts`（修改：toggle-floating/open-main）
  - `packages/shared/src/ipc.ts`（修改：窗口通道类型）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `icp:window:toggle-floating` 使悬浮窗显示/隐藏，返回 `{visible}` 与真实状态一致；`icp:window:open-main` 显示并聚焦主窗口。
  - [ ] 悬浮窗初始 520×420，可缩放至最小 380×260、最大 900×720（超出被 clamp）；frameless 且可拖拽、可缩放。
  - [ ] 点击关闭按钮仅隐藏（进程/窗口仍存在），再次 toggle 恢复显示且位置不丢。
  - [ ] 退出应用时悬浮窗被销毁，无残留窗口/进程；重启后恢复上次几何（越界自动校正）。
  - [ ] 代码中不存在 `setContentProtection` 调用（`rg` 证据）；窗口标题/常显区域包含产品名与"AI 辅助"标识。
  - [ ] 悬浮窗不进入"幽灵模式"：始终可由用户通过快捷键/IPC/托盘恢复显示。
- **测试用例**：
  - `UT-WIN-001` — 尺寸 clamp（380×260/900×720 边界）、几何序列化与越界校正。
  - `E2E-FLOAT-001` — 悬浮窗显示/隐藏/拖拽/缩放（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 40」）

---

### TASK-044 悬浮窗页面与问答复用（FloatingView）

> Sprint 3 ｜ 预估 1d ｜ 优先级 P1

- **任务 ID**：TASK-044
- **任务名称**：悬浮窗页面与问答复用（FloatingView）
- **需求描述**：实现 `FloatingView` 紧凑问答界面：复用 `useSseChat` 的流式问答能力，提供问题输入、发送/停止、流式回答摘要、复制、"打开主窗口"入口；处理快捷键 `quick_send` 触发聚焦输入。对应 FR-013、基线 §10、ELECTRON.md 悬浮窗页面。
- **技术实现**：
  - `src/views/FloatingView.vue` + `FloatingLayout`：紧凑工具栏（产品名 + "AI 辅助"标识 + 打开主窗口按钮）、消息区（最近回答 + 上下文摘要）、输入区（多行输入，Enter 发送/Shift+Enter 换行）。
  - 复用 `useSseChat`/`sse-parser`；会话选择：悬浮窗使用独立默认会话或最近会话（避免污染主窗口当前会话，具体规则在任务报告记录并与 PRD 场景 S2 对齐）。
  - 回答渲染：代码块高亮 + 复制按钮（复用 TASK-031/032 组件，尺寸紧凑模式）。
  - `quick_send` 事件：聚焦输入框并选中内容（不自动发送，避免误发）。
  - 状态：无供应商引导（紧凑文案 + 打开主窗口配置）、流式错误条、停止生成。
- **前置依赖**：TASK-043、TASK-030
- **修改文件**：
  - `apps/desktop/src/views/FloatingView.vue`（修改：紧凑问答界面）
  - `apps/desktop/src/layouts/FloatingLayout.vue`（修改：布局与拖拽区 CSS）
  - `apps/desktop/src/components/floating/*.vue`（新增：工具栏/消息/输入）
  - `apps/desktop/src/App.vue`（修改：浮窗路由适配）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 悬浮窗可完成提问→流式回答→停止→复制闭环；回答渲染含代码高亮与复制按钮。
  - [ ] 悬浮窗拖动区域与可交互区域正确（拖拽标题区不误触按钮，输入框可聚焦）。
  - [ ] `quick_send` 事件触发后输入框聚焦（不自动发送）。
  - [ ] "打开主窗口"按钮显示并聚焦主窗口；无供应商时显示紧凑引导并可跳转主窗口配置页。
  - [ ] 悬浮窗与主窗口数据隔离/共享规则符合任务报告约定（不出现"主窗口看不到悬浮窗产生的会话"的意外）。
  - [ ] 紧凑布局在 380×260 最小尺寸下不溢出、关键按钮可用。
- **测试用例**：
  - `UT-FLOAT-001` — 浮窗页面状态（发送/停止/错误/引导）与 quick_send 聚焦。
  - `E2E-FLOAT-002` — 悬浮窗提问→流式回答→复制（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 41」）

---

### TASK-045 全局快捷键注册与触发事件

> Sprint 3 ｜ 预估 1d ｜ 优先级 P1

- **任务 ID**：TASK-045
- **任务名称**：全局快捷键注册与触发事件
- **需求描述**：实现 `globalShortcut` 注册/更新/注销与 `icp:shortcut:list`/`icp:shortcut:update` IPC，触发 `icp:event:shortcut-triggered`（`toggle_floating`/`quick_send`）；默认 `CommandOrControl+Shift+Space` 呼出悬浮窗、`CommandOrControl+Shift+Enter` 快速发送。对应 FR-014、基线 §5/§6.2、ELECTRON.md 快捷键。
- **技术实现**：
  - `electron/main/ipc/shortcut.ts` + `main/shortcut.ts`：启动 READY 后从后端设置读取 `ui.shortcut.toggleFloating`/`ui.shortcut.quickSend`（经 `backend-client` 调 `GET /settings`）并注册；`globalShortcut.register` 返回 false（冲突）→ `{ok:false,conflict:accelerator}`；`unregisterAll` 在退出时执行。
  - `icp:shortcut:list` 返回 `[{action,accelerator,registered}]`；`icp:shortcut:update` 接收 `{action,accelerator}`，校验 accelerator 格式（Electron `globalShortcut` 语法），重新注册并返回结果；持久化由渲染层调用 `PUT /settings` 完成（主进程不直接写业务设置，保持 ADR-012 分域）。
  - 触发：`toggle_floating` → 调窗口 toggle；`quick_send` → 向悬浮窗发送事件（若悬浮窗隐藏则先显示）；`icp:event:shortcut-triggered` 广播给渲染进程。
  - 启动失败策略：注册冲突不阻塞启动，记录 WARN 并在 `list` 中标记 `registered:false`；设置页展示冲突（TASK-046）。
- **前置依赖**：TASK-011、TASK-043
- **修改文件**：
  - `apps/desktop/electron/main/shortcut.ts`（新增）
  - `apps/desktop/electron/main/ipc/shortcut.ts`（新增）
  - `apps/desktop/electron/main/index.ts`（修改：READY 后注册、退出注销）
  - `packages/shared/src/ipc.ts`（修改：快捷键通道与事件类型）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 默认 `Ctrl+Shift+Space` 呼出/隐藏悬浮窗；`Ctrl+Shift+Enter` 聚焦悬浮窗输入（快速发送语义）。
  - [ ] `icp:shortcut:list` 返回两个 action 及其 accelerator/registered 状态；与后端设置键一致。
  - [ ] `icp:shortcut:update` 更新后旧快捷键失效、新快捷键生效；非法 accelerator 返回 `{ok:false}` 并保持原快捷键。
  - [ ] 冲突场景（占用同一组合键）返回 `{ok:false,conflict}` 且不覆盖原注册；不导致应用崩溃。
  - [ ] 应用退出后快捷键全部注销（关闭应用后组合键恢复系统行为）。
  - [ ] 快捷键触发事件被渲染进程接收（事件名/载荷与基线 §5 一致）。
- **测试用例**：
  - `UT-SHORT-001` — accelerator 格式校验、注册冲突返回结构、动作映射。
  - `E2E-SHORT-001` — 默认快捷键呼出/隐藏悬浮窗（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 42」）

---

### TASK-046 快捷键查看/修改与冲突处理 UI

> Sprint 3 ｜ 预估 1d ｜ 优先级 P1

- **任务 ID**：TASK-046
- **任务名称**：快捷键查看/修改与冲突处理 UI
- **需求描述**：在设置页提供快捷键列表（动作/当前按键/注册状态）、按键录制修改、冲突提示与回滚、恢复默认；修改后经 `PUT /settings` 持久化并通过 IPC 重新注册。对应 FR-014、基线 §10（快捷键可在设置中查看）。
- **技术实现**：
  - `components/settings/ShortcutSettings.vue`：展示 `icp:shortcut:list` 结果；点击"修改"进入录制态（监听 keydown，组合键转 Electron accelerator 字符串，Esc 取消）；保存前校验（不允许单键、必须含修饰键）；调用 `icp:shortcut:update` → 成功则 `PUT /settings` 对应键；失败（冲突）显示"被其他程序占用：<accelerator>"并回滚显示旧值。
  - 恢复默认按钮：恢复 `CommandOrControl+Shift+Space`/`CommandOrControl+Shift+Enter`。
  - 状态提示：`registered:false` 时显示警告（可能被系统/其他应用占用）。
  - 可访问性：录制态有明确提示，按钮可键盘操作。
- **前置依赖**：TASK-045、TASK-037
- **修改文件**：
  - `apps/desktop/src/components/settings/ShortcutSettings.vue`（新增）
  - `apps/desktop/src/views/SettingsView.vue`（修改：接入快捷键分区）
  - `apps/desktop/src/stores/settings.ts`（修改：快捷键设置读写）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 设置页展示两个动作的当前快捷键与注册状态，值与 `GET /settings` 一致。
  - [ ] 录制新组合键后可保存，旧键失效、新键生效，重启后保持。
  - [ ] 冲突时显示冲突提示并回滚为原快捷键，`GET /settings` 未被写坏。
  - [ ] 非法输入（单键、空、无效修饰键）被拒绝并提示，不发起请求。
  - [ ] 恢复默认后两个快捷键恢复默认值并生效。
  - [ ] `registered:false` 的动作有显式警告文案（不静默）。
- **测试用例**：
  - `UT-SHORT-002` — 录制/校验/冲突回滚/恢复默认的组件与 store 行为。
  - `E2E-SHORT-002` — 改键生效并持久化（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 43」）

---

### TASK-047 系统托盘（菜单/显示主窗口/显示悬浮窗/退出）

> Sprint 3 ｜ 预估 0.5d ｜ 优先级 P1

- **任务 ID**：TASK-047
- **任务名称**：系统托盘（菜单/显示主窗口/显示悬浮窗/退出）
- **需求描述**：实现系统托盘：托盘图标、悬停提示、右键菜单（显示主窗口 / 显示悬浮窗 / 退出）、点击图标行为；`tray.enabled=false` 时不创建托盘。对应 FR-002（支撑能力并入）、基线 §5/§6.2、PRD FR-002 设计补充。
- **技术实现**：
  - `electron/main/windows/tray.ts`：`new Tray(resources/tray.png)`；`setToolTip('Interview Copilot')`；`Menu.buildFromTemplate([显示主窗口, 显示悬浮窗, 分隔, 退出])`；"退出"调用应用退出流程（与主窗口关闭语义区分：主窗口关闭=退出整机应用，见 PRD FR-002 设计补充）。
  - 读取 `tray.enabled`（启动时从后端设置读取；不可用则默认 true）；关闭托盘后不出现幽灵入口。
  - 生命周期：应用 ready 后创建；退出前 `tray.destroy()`；单实例下只有一个托盘图标。
  - 图标资源使用 `apps/desktop/resources/tray.png`（真实图标在 TASK-052 定稿，本任务先用占位并记录）。
- **前置依赖**：TASK-011、TASK-043
- **修改文件**：
  - `apps/desktop/electron/main/windows/tray.ts`（新增）
  - `apps/desktop/electron/main/index.ts`（修改：托盘创建/销毁/设置联动）
  - `apps/desktop/resources/tray.png`（新增/修改：托盘图标）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 启动后托盘出现，悬停提示为产品名；右键菜单包含三项且文案正确。
  - [ ] "显示主窗口"聚焦主窗口；"显示悬浮窗"显示悬浮窗；"退出"执行完整退出流程（无残留进程）。
  - [ ] 点击托盘图标出现/聚焦主窗口（行为与菜单一致或按 ELECTRON.md 约定）。
  - [ ] `tray.enabled=false` 时不创建托盘；应用其余功能不受影响。
  - [ ] 退出后托盘图标消失（无残留图标）。
  - [ ] 托盘菜单不含任何"隐藏/隐身"类功能（红线 R-04/R-05）。
- **测试用例**：
  - `UT-TRAY-001` — 菜单模板/启用开关逻辑/销毁顺序。
  - `E2E-TRAY-001` — 托盘菜单三入口（TASK-042 后自动化，必要时手工）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 44」）

---

### TASK-048 主题切换（system/light/dark 与 tokens 持久化）

> Sprint 3 ｜ 预估 1d ｜ 优先级 P1

- **任务 ID**：TASK-048
- **任务名称**：主题切换（system/light/dark 与 tokens 持久化）
- **需求描述**：实现主题三态切换：`app.theme=system|light|dark`，默认 `system` 跟随系统；切换后即时生效并经 `PUT /settings` 持久化；Element Plus 暗色变量与 Tailwind tokens 同步；主进程 `nativeTheme.themeSource` 跟随设置。对应 FR-003（支撑能力并入）、基线 §6.2/§10/ADR-012。
- **技术实现**：
  - 渲染层：`src/composables/useTheme.ts` + `stores/settings.ts`：读取 `app.theme`，system 时监听 `matchMedia('(prefers-color-scheme: dark)')`；在 `<html>` 设置 `data-theme="light|dark"`；Element Plus 暗色变量（`html.dark` 或自定义）与 Tailwind `darkMode:'class'` 对齐。
  - 主进程：`nativeTheme.themeSource = 'system'|'light'|'dark'`（影响原生控件/滚动条），设置变化时同步；不改变窗口内容加载。
  - 持久化：切换即 `PUT /settings {items:{'app.theme':value}}`；失败回滚 UI 并提示。
  - 主题 tokens：颜色/背景/文字/边框/危险色在 `src/styles/*` 中定义 light/dark 两套变量，组件不得写死颜色。
- **前置依赖**：TASK-010、TASK-037
- **修改文件**：
  - `apps/desktop/src/composables/useTheme.ts`（新增）
  - `apps/desktop/src/styles/{tailwind.css,element-theme.css}`（修改：light/dark tokens）
  - `apps/desktop/tailwind.config.ts`（修改：`darkMode:'class'`、颜色 tokens）
  - `apps/desktop/src/views/SettingsView.vue`（修改：主题切换项）
  - `apps/desktop/electron/main/index.ts`（修改：nativeTheme 同步）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 默认 `system` 跟随系统深浅色变化（模拟系统切换后 UI 200 ms 内跟随）；选择 light/dark 后强制对应主题。
  - [ ] 切换后立即生效并持久化（重启后保持所选主题）；`GET /settings` 值为 light/dark/system。
  - [ ] 深浅色下 Element Plus 组件（按钮/表单/弹窗）与 Tailwind 样式均正确，无对比度过低/白块（视觉抽查 list）。
  - [ ] 主题切换不导致页面重载/会话丢失/滚动跳动。
  - [ ] `system` 模式下系统主题变化时不需要重启应用即跟随。
  - [ ] 保存失败（模拟）时 UI 回滚到原主题并提示。
- **测试用例**：
  - `UT-THEME-001` — 主题解析/系统监听/持久化回滚、tokens 两套齐全。
  - `E2E-THEME-001` — 切换主题并重启保持（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 45」）

---

### TASK-049 供应商与模型管理 UI（CRUD/测试/同步/Key 掩码）

> Sprint 3 ｜ 预估 2d ｜ 优先级 P0

- **任务 ID**：TASK-049
- **任务名称**：供应商与模型管理 UI（CRUD/测试/同步/Key 掩码）
- **需求描述**：实现 `ProvidersView` 与模型管理：供应商列表（内置/自定义、启用态、Key 掩码 `hasCredential/keyHint`）、新增/编辑/删除、API Key 输入（只写不读）、连通性测试（延迟/模型数）、模型同步与模型 CRUD、默认模型设置。对应 FR-009/FR-010、基线 §7.1/§9.1、API.md §5.3/§5.4。
- **技术实现**：
  - `src/views/ProvidersView.vue` + `components/provider/{ProviderList,ProviderForm,ProviderTestDialog,ModelList,ModelForm}.vue`；`services/provider-api.ts` 封装 `/providers`、`/models` 端点。
  - Key 输入：`el-input type=password show-password=false`；说明"保存到 Windows 凭据管理器（失败时降级 DPAPI）"；编辑时显示"已配置 Key（末四位 ****1234）"+替换按钮，**不显示明文**；清空 Key 的行为按 API.md（空 `apiKey` 不覆盖）实现。
  - 测试：调用 `POST /providers/{id}/test`，展示 `ok/latencyMs/models` 或错误码+文案；失败可重试。
  - 同步：`POST /providers/{id}/models/sync`，展示 `imported/updated/items`；失败提示。
  - 模型：列表/新增/编辑（显示名/上下文/最大输出/温度/流式/推理/启用/默认）/删除；默认模型单选；删除二次确认。
  - 凭据降级横幅：若后端提供降级/不可用状态（TASK-016），显示"当前使用 DPAPI 降级存储"或"凭据存储不可用"横幅（状态来源按 TASK-016 评审结论，不私增 API）。
  - 状态：加载/空/错误三态；内置供应商可编辑/删除（API.md 约定），删除二次确认并说明"种子不会重建"。
- **前置依赖**：TASK-017、TASK-018、TASK-023、TASK-037
- **修改文件**：
  - `apps/desktop/src/views/ProvidersView.vue`（修改：完整管理界面）
  - `apps/desktop/src/components/provider/*.vue`（新增）
  - `apps/desktop/src/services/provider-api.ts`（新增）
  - `apps/desktop/src/stores/provider.ts`（修改：供应商/模型状态与 action）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 供应商列表展示 5 个内置供应商及名称/协议/baseUrl/启用态/Key 状态（`keyHint` 末四位），任何位置不出现 Key 明文。
  - [ ] 新增供应商（含 API Key）成功后列表出现该项且 `hasCredential=true`；Key 只写不读（编辑表单显示掩码）。
  - [ ] 编辑供应商可改名称/baseUrl/启用/排序；替换 Key 生效；不填 Key 不破坏原凭据。
  - [ ] 删除供应商二次确认后列表刷新；内置供应商删除提示"不会自动重建"。
  - [ ] "测试连通性"显示成功（延迟/模型数）或错误码+文案；失败可重试。
  - [ ] "同步模型"显示 `imported/updated` 计数，模型列表刷新。
  - [ ] 模型新增/编辑/删除/设默认可用；默认唯一；删除默认模型后无默认标记提示。
  - [ ] 凭据降级/不可用状态在供应商页可见（数据源按 TASK-016 约定）。
  - [ ] 表单校验（code 规则/baseUrl/温度范围）与后端一致，错误定位到字段。
- **测试用例**：
  - `UT-PROVUI-001` — Key 掩码展示、表单校验、测试/同步结果状态机。
  - `UT-PROVUI-002` — 模型列表/默认唯一/删除确认的组件行为。
  - `E2E-PROV-001` — 新增供应商→测试连通→同步模型（TASK-042 后自动化，需桩上游）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 46」）

---

### TASK-050 设置页完善与关于页（透明度/置顶/隐私/数据目录/日志/版本）

> Sprint 3 ｜ 预估 1.5d ｜ 优先级 P1

- **任务 ID**：TASK-050
- **任务名称**：设置页完善与关于页（透明度/置顶/隐私/数据目录/日志/版本）
- **需求描述**：补全设置页：悬浮窗透明度（0.6–1.0 实时预览）、始终置顶、托盘开关、隐私开关、数据目录/日志目录展示与打开入口、版本信息；实现 `AboutView`：版本、运行环境、数据/日志路径、凭据后端状态、授权与红线声明。对应 FR-003/FR-013、基线 §9.1/§10、SECURITY.md §10。
- **技术实现**：
  - 设置页新增分区：悬浮窗（`ui.floating.opacity` 滑块 0.6–1.0 实时调 `icp:window:set-opacity`；`ui.floating.alwaysOnTop` 开关调 `icp:window:set-always-on-top`）、通用（`tray.enabled` 开关，提示需重启生效或即时生效由任务报告记录）。
  - 数据/日志：展示 `icp:app:get-info` 的 `dataDir`；日志路径（`logs/main.log`/`logs/server.log`）；"打开数据目录"用 `icp:app:open-data-dir`；打开日志目录若需新 IPC 通道，**必须先登记 ELECTRON.md/基线 ADR**，不得私增（本任务先以路径展示 + 打开数据目录为交付，日志打开入口按契约评审结论落地）。
  - `AboutView.vue`：产品名/版本 0.1.0、Electron/Chromium/Node 版本、平台 `win32`、数据目录、日志目录、凭据存储后端（CredMan/DPAPI，来源同 TASK-016）、授权声明与产品红线（R-01–R-06 摘要）、开源许可清单入口（静态文本）。
  - 隐私：`privacy.logPromptContent` 开关带后果说明；默认关闭。
- **前置依赖**：TASK-037、TASK-047、TASK-048
- **修改文件**：
  - `apps/desktop/src/views/SettingsView.vue`（修改：悬浮窗/托盘/隐私/目录分区）
  - `apps/desktop/src/views/AboutView.vue`（修改：完整关于页）
  - `apps/desktop/src/components/settings/{FloatingSettings,TraySettings}.vue`（新增）
  - `apps/desktop/electron/main/ipc/app.ts`（修改：open-data-dir/get-info 补全；如需日志通道先登记）
  - `packages/shared/src/ipc.ts`（修改：通道类型，如经批准新增）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 透明度滑块调整后悬浮窗立即变化（0.6–1.0，越界被 clamp），保存后重启保持。
  - [ ] 始终置顶开关对悬浮窗生效，对其他窗口无效；重启后保持。
  - [ ] 托盘开关按设置生效（关闭后无托盘、无幽灵入口）。
  - [ ] 隐私开关默认关闭，开启有明确后果提示；默认状态下日志不含提示词/回答内容。
  - [ ] 设置页与关于页均展示数据目录、日志目录、版本号、平台信息，路径真实存在。
  - [ ] "打开数据目录"通过 `icp:app:open-data-dir` 成功打开资源管理器；日志目录打开入口符合 IPC 契约（若未登记则仅展示路径并登记待办）。
  - [ ] 关于页含完整授权声明与 R-01–R-06 红线摘要，无隐藏/反监考类能力描述。
- **测试用例**：
  - `UT-SET-004` — 透明度/置顶/托盘开关的边界与持久化、关于页信息组装。
  - `E2E-SET-002` — 设置项保存→悬浮窗行为变化→重启保持（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 47」）

---

### TASK-051 悬浮窗透明度与置顶 IPC 落地

> Sprint 3 ｜ 预估 0.5d ｜ 优先级 P1

- **任务 ID**：TASK-051
- **任务名称**：悬浮窗透明度与置顶 IPC 落地
- **需求描述**：实现 `icp:window:set-opacity`（范围 0.6–1.0）与 `icp:window:set-always-on-top`（仅作用于悬浮窗）IPC，返回实际生效值；与设置项 `ui.floating.opacity`/`ui.floating.alwaysOnTop` 联动。对应 FR-013、基线 §5。
- **技术实现**：
  - `ipc/window.ts`：`set-opacity` 校验 `0.6 ≤ opacity ≤ 1.0`（越界 clamp 或返回 400 语义错误，按基线"范围 0.6–1.0"执行 clamp 并在任务报告记录），调用 `floatingWindow.setOpacity(value)`，返回 `{opacity}`；`set-always-on-top` 调用 `setAlwaysOnTop(enabled)`（仅悬浮窗，主窗口调用返回 `{enabled:false}` 或错误）。
  - 启动恢复：悬浮窗创建时按设置值应用透明度/置顶；IPC 变更后同步写设置（由渲染层调 `PUT /settings`，主进程不越权写业务设置）。
  - 防御：悬浮窗未创建时 IPC 调用返回明确状态（不抛未捕获异常）。
- **前置依赖**：TASK-043、TASK-011
- **修改文件**：
  - `apps/desktop/electron/main/ipc/window.ts`（修改：opacity/always-on-top handler）
  - `apps/desktop/electron/main/windows/floating-window.ts`（修改：启动时恢复透明度/置顶）
  - `packages/shared/src/ipc.ts`（修改：通道载荷类型）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] `set-opacity 0.8` 后悬浮窗透明度为 0.8，返回 `{opacity:0.8}`；0.5/1.5 被 clamp 到 0.6/1.0 并记录。
  - [ ] `set-opacity` 对主窗口无效（调用返回明确失败或不改变主窗口），不产生副作用。
  - [ ] `set-always-on-top true/false` 仅改变悬浮窗置顶状态，其他窗口不受影响。
  - [ ] 重启后按保存的设置恢复透明度与置顶。
  - [ ] 悬浮窗未创建时调用 IPC 返回明确结果（不崩溃、不抛未捕获异常）。
- **测试用例**：
  - `UT-WIN-002` — 透明度 clamp、置顶作用域、未创建窗口的防御分支。
  - `E2E-FLOAT-003` — 透明度/置顶生效并持久化（TASK-042 后自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 48」）

---

### TASK-052 主窗口自绘标题栏、启动画面与状态提示打磨

> Sprint 3 ｜ 预估 1d ｜ 优先级 P1

- **任务 ID**：TASK-052
- **任务名称**：主窗口自绘标题栏、启动画面与状态提示打磨
- **需求描述**：完善主窗口自绘标题栏（最小化/最大化还原/关闭按钮、拖拽区、产品名 + "AI 辅助"标识）、本地启动画面（不加载远程内容）、后端启动状态提示（STARTING/FAILED/重试/打开日志目录），并定稿应用图标资源。对应 FR-002、基线 §4/§5/§9.4、ELECTRON.md。
- **技术实现**：
  - `components/common/AppTitleBar.vue`：拖拽区（`-webkit-app-region: drag`）、三个窗口按钮（no-drag，调用 `icp:window:*`）、最大化状态图标同步（`icp:window:is-maximized` + 窗口事件）、标题显示 "Interview Copilot" 与"AI 辅助"标识（**不可通过设置隐藏**）。
  - 启动画面：`electron/main/windows/splash.html`（本地文件，CSP 允许内联样式但不允许远程资源）+ 主进程 `splash-window` 或在主窗口加载前显示；backend READY 后切换主窗口。
  - 状态提示：`icp:event:backend-status` 驱动页面顶部状态条（STARTING：启动中；FAILED：中文错误 + 重试 + 打开日志目录入口，按 IPC 契约实现）；失败时不出现空白窗口。
  - 图标：`resources/icon.ico`/`icon.png`/`tray.png` 定稿（产品名一致，不伪装其他应用），供 electron-builder 与窗口/托盘使用。
- **前置依赖**：TASK-009、TASK-011
- **修改文件**：
  - `apps/desktop/src/components/common/AppTitleBar.vue`（新增）
  - `apps/desktop/src/layouts/MainLayout.vue`（修改：接入标题栏/状态条）
  - `apps/desktop/electron/main/windows/splash.html`（新增）
  - `apps/desktop/electron/main/index.ts`（修改：启动画面与状态事件）
  - `apps/desktop/resources/{icon.ico,icon.png,tray.png}`（修改：定稿图标）
  - `apps/desktop/src/components/common/BackendStatusBar.vue`（新增）
- **验收标准**：
  - [ ] 标题栏三按钮可用（最小化/最大化还原/关闭），拖拽移动窗口正常，双击标题栏最大化/还原（按实现）。
  - [ ] 标题栏常显产品名与"AI 辅助"标识，且无设置项可隐藏（静态检查设置项）。
  - [ ] 启动过程显示本地启动画面，不发起任何远程请求（DevTools Network 断言）。
  - [ ] 后端 STARTING/FAILED 状态可见；FAILED 时提供重试与打开日志目录入口（入口按 IPC 契约）。
  - [ ] 图标与产品名一致，未伪装其他应用；安装包/窗口/托盘图标一致。
  - [ ] 最大化状态变化时按钮图标正确切换（事件同步，无状态错位）。
- **测试用例**：
  - `UT-WIN-003` — 标题栏事件与最大化状态映射、状态条状态机。
  - `E2E-WIN-001` — 标题栏按钮/拖拽/最大化（TASK-042 后自动化）。
  - `E2E-WIN-002` — 启动画面本地加载、无远程请求（Network 断言）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 49」）

---

### TASK-053 流式渲染与交互体验优化（批量 flush/节流/回到底部）

> Sprint 3 ｜ 预估 1d ｜ 优先级 P1

- **任务 ID**：TASK-053
- **任务名称**：流式渲染与交互体验优化（批量 flush/节流/回到底部）
- **需求描述**：优化流式问答体验：批量 flush（50 ms/24 字符）、Markdown 增量渲染节流（80 ms）、滚动策略、生成中占位与"停止生成"、首字提示、长回答性能；确保低配机器可用。对应 FR-012、基线 §10。
- **技术实现**：
  - 调整 `useSseChat` flush 策略与 `useMarkdown` 节流参数，统一到可配置常量（`packages/shared/src/constants.ts`），避免散落魔法值。
  - UI：生成中显示光标/占位；"停止生成"按钮位置明显；首字前显示"思考中"（有 reasoning 事件时显示推理折叠区，默认折叠，不显示推理文本正文以免干扰——按 AI-INTEGRATION 约定）。
  - 长回答（>10k 字）滚动流畅性：减少不必要响应式更新、避免全量重渲染；必要时对消息列表做 `v-memo`/分段渲染（不引入虚拟列表，除非性能不达标并登记）。
  - 交互细节：发送后输入框清空但保留草稿（可选）；错误/停止后按钮态恢复；切页不中断流（或在切页时提示）。
- **前置依赖**：TASK-030、TASK-031、TASK-035
- **修改文件**：
  - `apps/desktop/src/composables/useSseChat.ts`（修改：flush 策略/常量）
  - `apps/desktop/src/composables/useMarkdown.ts`（修改：节流）
  - `packages/shared/src/constants.ts`（修改：流式渲染常量）
  - `apps/desktop/src/components/chat/{MessageItem,ChatInput}.vue`（修改：生成中/停止/推理折叠）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 高频 delta 下渲染次数受控（单测断言：≤ 每 50 ms 一次或每 24 字符一次），UI 无卡顿/闪烁。
  - [ ] 长回答（≥10k 字符）流式渲染时滚动跟随流畅（手工 + 帧率/耗时记录），无页面冻结。
  - [ ] 生成中显示明确状态（思考中/生成中），"停止生成"可点击且立即生效。
  - [ ] 首字显示时间与停止响应时间有实测记录（环境：基线 §1 实测机）。
  - [ ] reasoning 内容默认折叠且可展开；不显示在正文中。
  - [ ] 切换页面/最小化再恢复后流式内容不丢失（或在切页策略上有明确提示）。
- **测试用例**：
  - `UT-CHAT-005` — flush/节流参数生效、生成中状态机、推理折叠逻辑。
  - `E2E-CHAT-004` — 长回答流式渲染与停止生成（TASK-042 后自动化/手工）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 50」）

---

### TASK-054 前端资源与启动性能优化

> Sprint 3 ｜ 预估 1d ｜ 优先级 P1

- **任务 ID**：TASK-054
- **任务名称**：前端资源与启动性能优化
- **需求描述**：优化渲染进程构建体积与启动性能：路由懒加载、vendor 拆分、Element Plus 按需导入有效性核查、图标按需引入、构建产物体积预算、启动耗时与内存基线记录。对应 FR-003、基线 §2.1/ADR-002/ADR-003。
- **技术实现**：
  - 路由懒加载（`component: () => import(...)`）；`electron.vite.config.ts` 的 `build.rollupOptions.output.manualChunks` 拆分 vue/element-plus/markdown 等 vendor；确认 `unplugin-vue-components` 按需导入生效（打包统计中不使用全量 element-plus）。
  - 图标：只引入使用的 `@element-plus/icons-vue` 图标（禁止 `import * as icons`）。
  - 预算：定义构建产物体积阈值（主 chunk/vendor 上限，具体数值在任务报告记录并与 TASK-057 安装包体积联动）；`scripts/verify.ps1` 增加产物体积检查（超阈值失败）。
  - 基线测量：记录冷启动到主窗口可见时间、主窗口到可交互时间、空载内存（`process.memoryUsage`/任务管理器），形成与 TASK-058 安装包验证可对比的表格。
  - 不做范围扩张（不引入 SSR/PWA/代码混淆）。
- **前置依赖**：TASK-010、TASK-030、TASK-042
- **修改文件**：
  - `apps/desktop/electron.vite.config.ts`（修改：manualChunks/体积预算）
  - `apps/desktop/src/router/index.ts`（修改：路由懒加载）
  - `apps/desktop/src/components/**`（修改：图标按需导入）
  - `scripts/verify.ps1`（修改：体积预算检查）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 路由懒加载生效（构建产物出现按页面 chunk）；首屏主 chunk 体积不超过预算阈值（阈值与实测值记录）。
  - [ ] 打包统计确认 Element Plus 按需导入（未把全量组件打入主 chunk）；图标仅含使用项。
  - [ ] 构建产物体积较优化前下降（给出前后对比数据），未引入远程资源。
  - [ ] 启动耗时/空载内存基线记录（≥3 次取中位数），并与基线 §1 实测机对应。
  - [ ] 体积超预算时 `npm run verify` 失败并指出超限 chunk。
  - [ ] 优化未改变功能行为（回归 E2E 通过）。
- **测试用例**：
  - `IT-PERF-001` — 构建产物 chunk/体积预算断言与前后对比记录。
  - `IT-PERF-002` — 启动耗时与内存测量脚本可复现（记录表格）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 51」）

---

### TASK-055 空态、引导态与离线可用性完善

> Sprint 3 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-055
- **任务名称**：空态、引导态与离线可用性完善
- **需求描述**：统一各页面空态/引导态/离线态：无供应商→"去配置供应商"、无模型、无历史会话、后端不可用横幅、网络不可达时本地功能可用提示；首次启动授权提示；确保加载态/空态/错误态覆盖全部页面。对应 FR-003、PRD §2.1/§3.3。
- **技术实现**：
  - 统一空态组件 `components/common/EmptyState.vue`（图标/标题/说明/主操作按钮）与 `LoadingState.vue`；各页面接入：问答（无供应商/无会话）、历史（无记录）、供应商（无供应商/加载失败）、设置（加载失败）、关于（信息缺失）。
  - 引导链：问答页无供应商 → 按钮跳 `/providers`；供应商页无 Key → 提示配置；无模型 → 提示同步或手工添加；引导文案不夸张、不承诺效果。
  - 离线/后端不可用：`icp:event:backend-status` 为 FAILED/STOPPED 时全局横幅"后端服务不可用" + 重试；本地数据（历史/设置）在后端不可用时展示为不可用而非空白（明确提示而非静默）。
  - 首次启动：关于页/问答页授权提示（PRD §2.1 可关闭提示条）与安装包用户说明一致；不新增持久化设置键。
  - 可访问性：空态主操作可键盘聚焦；加载态有 `aria-busy` 语义（尽力实现）。
- **前置依赖**：TASK-037、TASK-049、TASK-050
- **修改文件**：
  - `apps/desktop/src/components/common/{EmptyState,LoadingState,OfflineBanner}.vue`（新增）
  - `apps/desktop/src/views/{ChatView,HistoryView,ProvidersView,SettingsView,AboutView}.vue`（修改：三态接入）
  - `apps/desktop/src/layouts/MainLayout.vue`（修改：全局离线横幅）
  - 对应测试类（新增）
- **验收标准**：
  - [ ] 六个页面均具备加载态/空态/错误态，且三态有可区分文案与操作入口（逐页检查清单）。
  - [ ] 无供应商时问答页显示"去配置供应商"并可跳转；无模型时模型选择器显示引导。
  - [ ] 后端不可用时全局横幅出现，重试按钮可触发重新检查；不出现白屏/静默失败。
  - [ ] 无历史会话时历史页空态含"去提问"入口。
  - [ ] 授权提示条在首次进入问答页展示一次、可关闭、不新增设置键；文案包含"须获得面试方/考试方明确授权"。
  - [ ] 空态/引导态不含"隐藏使用""规避监考"等红线表述。
- **测试用例**：
  - `UT-UI-003` — 空态/加载态/离线横幅组件与页面分支渲染。
  - `E2E-UI-002` — 无供应商/无历史/后端不可用三种场景的引导（TASK-042 前手工，其后随 E2E 套件自动化）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 52」）

---

### TASK-056 Sprint 3 集成自测与缺陷修复

> Sprint 3 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-056
- **任务名称**：Sprint 3 集成自测与缺陷修复
- **需求描述**：对 Sprint 3 新增功能（悬浮窗/快捷键/托盘/主题/供应商 UI/性能优化）执行集成回归，修复发现缺陷，更新文档与风险登记，确认 M3"桌面体验完整"。本任务**不新增功能**。对应 FR-013/FR-014、基线 §11。
- **技术实现**：
  - 回归矩阵：悬浮窗（显示/隐藏/拖拽/缩放/透明度/置顶/提问）、快捷键（默认/改键/冲突/退出注销）、托盘（三入口/开关）、主题（三态/重启保持）、供应商 UI（CRUD/测试/同步/Key 掩码/降级横幅）、设置/关于、空态/离线、性能基线。
  - 缺陷处理：按 TEST-PLAN 缺陷分级；P0/P1 必须修复并回归，P2 可登记已知问题（TASK-064 汇总），不得静默忽略。
  - 复测：修复后执行 `npm run verify` + `npm run test:e2e`（可用时）+ 手工矩阵；更新受影响的交付文档（ELECTRON/DEPLOYMENT/DEVELOPMENT 的相关段落）。
  - 记录：回归结果表（场景/步骤/预期/实际/结论/缺陷号）作为任务报告附件。
- **前置依赖**：TASK-042、TASK-043、TASK-044、TASK-045、TASK-046、TASK-047、TASK-048、TASK-049、TASK-050、TASK-051、TASK-052、TASK-053、TASK-054、TASK-055
- **修改文件**：
  - `apps/desktop/**`、`apps/server/**`（缺陷修复涉及的源码与测试）
  - `docs/{ELECTRON,DEPLOYMENT,DEVELOPMENT}.md`（修改：与实现对齐的段落；不改变基线约束）
  - 本文件 `docs/TASK-PLAN.md`（修改：§10 状态总表 Sprint 3 任务状态与 §12 风险更新）
- **验收标准**：
  - [ ] 回归矩阵全部场景执行完毕并记录结论；P0/P1 缺陷清零（或经 Lead 书面批准的延后项已登记）。
  - [ ] `npm run verify` 通过；`npm run test:e2e` 在可用环境下通过。
  - [ ] 悬浮窗/快捷键/托盘/主题/供应商 UI 的关键路径复测通过（至少各 1 条 E2E 或手工证据）。
  - [ ] 修复引入的改动均有对应测试或回归说明；无新增未登记 TODO。
  - [ ] 受影响的交付文档已更新且与实现一致（抽查 5 处）。
  - [ ] M3 出口标准逐条核对完成，遗留问题录入 §12 或已知问题清单。
- **测试用例**：
  - `E2E-REG-001` — Sprint 3 回归矩阵（悬浮窗/快捷键/托盘/主题/供应商 UI）。
  - `E2E-REG-002` — 跨 Sprint 关键链路回归（启动→问答→历史→悬浮窗→退出）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 53」）

---

## 9. Sprint 4 任务详表（TASK-057–TASK-064）

**Sprint 目标（基线 §12，逐字）**：打包与安装验证、测试收口、文档更新、CHANGELOG、用户使用说明、V0.1 验收。

**Sprint 4 出口标准**：基线 §11 验收冒烟全通过——"安装 → 启动 → 主窗口显示 → `/health` UP → DB 迁移成功 → 配置供应商 Key → 提问流式回答 → 复制 → 历史持久化 → 悬浮窗/快捷键 → 退出无残留进程 → 卸载保留数据"。

**内部实现顺序（依赖链）**：TASK-057 → TASK-058 → TASK-059 → TASK-060 → TASK-061 → TASK-062 → TASK-063 → TASK-064。

---

### TASK-057 完整构建流水线与版本一致性校验

> Sprint 4 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-057
- **任务名称**：完整构建流水线与版本一致性校验
- **需求描述**：在干净工作树上从零执行完整构建（`npm ci` → `build:server` → `build:jre` → `build:installer`），确保可复现、版本号三处一致、产物命名/内容符合基线 §11；记录构建耗时与产物校验和。对应 FR-018、基线 §11、DEPLOYMENT.md。
- **技术实现**：
  - 新增/完善 `scripts/build-installer.ps1` 的"干净构建"模式（清理 `build/`、`dist/`、`out/`、`target/` 后重建）。
  - 版本一致性校验：脚本读取根 `package.json`、`apps/desktop/package.json`、`apps/server/pom.xml` 的版本，断言均为 `0.1.0`；不一致即失败。
  - 产物校验：安装包命名 `InterviewCopilot-0.1.0-x64-setup.exe`；生成 SHA-256 校验和并写入 `dist/SHA256SUMS.txt`；记录 jar/jre/安装包体积。
  - 构建日志：保留关键步骤输出；失败时输出可操作的修复提示（依赖未安装/Java 版本不符/端口占用等）。
  - 与 TASK-054 的体积预算联动：超过预算记录但不阻塞（阻塞条件由 TASK-064 发布检查单决定）。
- **前置依赖**：TASK-012、TASK-056
- **修改文件**：
  - `scripts/build-installer.ps1`（修改：干净构建/校验和）
  - `scripts/verify.ps1`（修改：版本一致性检查步骤）
  - `apps/desktop/package.json`、`package.json`、`apps/server/pom.xml`（修改：确认版本一致，如需修正）
  - `dist/SHA256SUMS.txt`（构建产物，gitignore，不入库）
- **验收标准**：
  - [ ] 在干净工作树执行完整构建链路一次成功，各步骤退出码 0；构建耗时记录在案。
  - [ ] 版本 `0.1.0` 在三处一致（脚本断言），`electron-builder.yml` 的 artifactName 解析结果与产物名一致。
  - [ ] 安装包/jar/JRE 体积记录；生成 SHA-256 校验和文件。
  - [ ] 重复构建两次的产物命名/版本/校验步骤一致（可复现性；字节级不要求完全一致，差异需说明）。
  - [ ] 构建失败场景（如 Java 版本不符/依赖缺失）给出可操作提示并非 0 退出。
  - [ ] 构建产物中不含测试 Key、`.env`、源码 map（如需 sourcemap 另有策略，V0.1 不发布）。
- **测试用例**：
  - `UT-BUILD-002` — 版本一致性/命名模板/校验和脚本逻辑。
  - `IT-BUILD-002` — 干净构建全链路执行记录（耗时/体积/校验和）。
  - `E2E-PKG-002` — 产物安装→启动冒烟（与 TASK-058 衔接）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 54」）

---

### TASK-058 安装/卸载/升级回滚验证与 SmartScreen 说明落地

> Sprint 4 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-058
- **任务名称**：安装/卸载/升级回滚验证与 SmartScreen 说明落地
- **需求描述**：在 Windows 11（Win10 21H2 若环境可得）验证安装/卸载/覆盖升级/回滚到旧版，确认 `perMachine=false`、快捷方式、卸载保留 `%APPDATA%\InterviewCopilot`、无残留进程；未签名导致的 SmartScreen 提示与处理方式写入 DEPLOYMENT.md 与用户说明。对应 FR-018、基线 §11、ADR-011。
- **技术实现**：
  - 安装验证：普通用户（非管理员）运行安装包 → 自定义安装目录 → 桌面/开始菜单快捷方式 → 启动 → `/health` UP → 退出 → 无残留。
  - 卸载验证：控制面板卸载 → 应用文件与快捷方式移除 → `%APPDATA%\InterviewCopilot` 保留（DB/日志/窗口状态）→ 重装后历史数据仍在。
  - 升级/回滚：安装 `0.1.0` → 覆盖安装同版本（验证数据保留）→ 回滚旧包（若存在历史构建）→ 数据兼容性说明；V0.1 无自动更新，回滚=卸载后安装旧包并保留数据目录。
  - SmartScreen：记录首次运行提示文案与"更多信息→仍要运行"路径；在 `DEPLOYMENT.md` 与用户说明中明示"未签名（ADR-011）"；提供安装包校验和验证方式（`Get-FileHash`）。
  - 敏感文件扫描：解包安装包（`7z`/`asar` 检查）确认无源码 map、测试 Key、证书、`.env`、调试符号；`resources/app.asar` 中无明文密钥。
  - Win10 兼容：如无 Win10 环境，标注"未实测"并登记 §12 风险，不得宣称已验证。
- **前置依赖**：TASK-057
- **修改文件**：
  - `docs/DEPLOYMENT.md`（修改：安装/卸载/升级回滚/SmartScreen/校验和/兼容性说明；不改变基线约束）
  - `scripts/smoke.ps1`（修改：配合安装验证的参数与检查项）
  - 本文件 `docs/TASK-PLAN.md`（修改：§12 风险与 §10 状态）
- **验收标准**：
  - [ ] 非管理员用户可完成安装（`perMachine=false` 生效）、可自定义安装目录、创建桌面+开始菜单快捷方式。
  - [ ] 安装后启动 → 主窗口 → `/health` UP → 退出无残留进程；日志与数据写入 `%APPDATA%\InterviewCopilot`。
  - [ ] 卸载后应用文件/快捷方式移除，`%APPDATA%\InterviewCopilot` 数据保留；重装后历史与设置恢复。
  - [ ] 覆盖安装同版本/回滚旧包后数据可读、应用可启动；不出现迁移失败。
  - [ ] SmartScreen 提示行为记录在案，DEPLOYMENT.md 与用户说明包含"未签名（ADR-011）"与校验和验证方法。
  - [ ] 安装包内无源码 map/测试 Key/证书/`.env`（扫描证据）；未签名事实未被描述为"已签名/已认证"。
  - [ ] Windows 10 21H2 若不可得，明确标注"未实测"并登记风险；不得虚构 Win10 验证结果。
- **测试用例**：
  - `IT-BUILD-003` — 安装包敏感文件/明文密钥扫描。
  - `E2E-PKG-003` — 安装→启动→卸载→数据保留→重装恢复。
  - `E2E-PKG-004` — Win10 21H2 安装冒烟（环境不可得则标注未覆盖并登记风险）。
- **当前状态**：DONE（2026-12-03；证据见 docs/reports/TEST-REPORT-V0.1.md「批次 55」）

---

### TASK-059 测试收口（覆盖率、测试报告、缺陷登记）

> Sprint 4 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-059
- **任务名称**：测试收口（覆盖率、测试报告、缺陷登记）
- **需求描述**：执行全量测试（UT/IT/E2E）并收口：汇总覆盖率、生成测试报告、按 TEST-PLAN 分级登记与处理缺陷、输出已知问题清单；确认无 P0/P1 未关闭缺陷。对应 FR-001、基线 §11、TEST-PLAN.md。
- **技术实现**：
  - 执行 `npm run test:server`、`npm run test:desktop`、`npm run test:e2e`（可用环境）与 `npm run verify`；汇总通过/失败/跳过数量、覆盖率（前后端）、E2E 耗时与稳定性（重复执行）。
  - 缺陷分级按 TEST-PLAN.md（如 P0 阻断发布 / P1 必须修复 / P2 可登记 / P3 建议）；P0/P1 必须修复并回归；P2/P3 进入 TASK-064 已知问题清单。
  - 测试报告：**落盘 `docs/reports/TEST-REPORT-0.1.0.md`**（按 TEST-PLAN.md 报告规范；`test-results/` 原始产物 gitignore）；覆盖率对比 TASK-040 基线；**TEST-PLAN.md 只回填状态/已知问题，不混写执行结果**。
  - 用例映射：落盘 `docs/reports/TEST-MAPPING-0.1.0.md`（任务归属编号 ↔ TEST-PLAN 全局编号逐条映射，按 §4.3 前缀范围细化），供 TASK-060 复验。
  - 收口检查：测试用例与 TEST-PLAN.md 的映射完整性（本文 §4 编号 ↔ TEST-PLAN.md 条目），缺失条目补齐或登记。
- **前置依赖**：TASK-028、TASK-042、TASK-056
- **修改文件**：
  - 本文件 `docs/TASK-PLAN.md`（修改：§10 状态、§12 风险）
  - `docs/reports/TEST-REPORT-0.1.0.md`（新增：测试报告，见任务报告规范）
  - `docs/reports/TEST-MAPPING-0.1.0.md`（新增：任务归属编号 ↔ TEST-PLAN 编号映射）
  - `docs/TEST-PLAN.md`（修改：仅补充"执行记录/已知问题"章节，不改变测试策略与编号体系）
  - 缺陷修复涉及的源码/测试（如收口期发现缺陷）
- **验收标准**：
  - [ ] 全量测试执行完成并汇总：通过/失败/跳过数、覆盖率、E2E 结果；报告附任务报告。
  - [ ] 覆盖率不低于 TEST-PLAN.md 门槛；较 TASK-040 基线无显著回退（回退需说明理由并登记）。
  - [ ] 无 P0/P1 未关闭缺陷；P2/P3 全部登记到已知问题清单（含影响/规避方式）。
  - [ ] E2E 套件连续执行 ≥3 次无 flaky（失败率 0；如有 flaky 已修复或标注隔离）。
  - [ ] 本文 §4 预留用例编号与 TEST-PLAN.md 条目映射完整（无悬空编号/无未登记用例）。
  - [ ] 测试报告（`docs/reports/TEST-REPORT-0.1.0.md`）与用例映射表（`docs/reports/TEST-MAPPING-0.1.0.md`）已落盘；TEST-PLAN.md 仅回填状态/已知问题，未混写执行结果。
- **测试用例**：
  - `UT-COV-002` — 覆盖率门禁最终核对（前后端阈值达标）。
  - `IT-COV-002` — 测试用例编号映射完整性检查（TASK-PLAN ↔ TEST-PLAN）。
  - `E2E-REG-003` — 全量回归矩阵（Sprint 0–3 关键链路）。
- **当前状态**：DONE（2026-12-03；报告见 docs/reports/TEST-REPORT-0.1.0.md）

---

### TASK-060 文档终稿与跨文档一致性检查

> Sprint 4 ｜ 预估 1.5d ｜ 优先级 P0

- **任务 ID**：TASK-060
- **任务名称**：文档终稿与跨文档一致性检查
- **需求描述**：按基线 §15 一致性清单逐项核验 12 份交付文档与仓库实现，形成一致性报告；修订本文与由本任务负责的通用文档（README/DEVELOPMENT）中的偏差；其他文档问题提交给对应维护人并跟踪关闭。输入包含并行审查报告 `docs/_review/review-*.md`（如 `review-plan-a.md`），对其中 P0/P1 问题逐条复验并关闭。对应基线 §13/§15。
- **技术实现**：
  - 核验清单（基线 §15 的 12 项）：端口/前缀/令牌/`ICP_*`；DB 文件名/表列名/迁移/WAL/池参数；错误码枚举；SSE 事件名与字段；IPC 通道与 preload；窗口名/路由/快捷键/设置键；供应商 code/base_url/protocol；版本矩阵；TASK ID/依赖/Sprint 划分；产品红线表述；路径与产物名；每文档"功能/边界/异常/验收"与任务字段齐全。
  - 自动化辅助：用脚本/检索核对可达项（错误码集合、IPC 通道集合、路由集合、版本号、端口、路径），不可自动核对的（语义一致性）人工双人复核。
  - 差异处理：本文档自身问题直接修订；其他文档问题记录"文档/位置/差异/建议/维护人/状态"并推动关闭；涉及基线的差异必须走 ADR，不得直接改基线。
  - 审查报告复验：读取 `docs/_review/review-*.md`，逐条对 P0/P1 问题标记"已修复/不成立（附证据）/延后（须 Lead 批准）"，在一致性报告中给出关闭率；未关闭的 P0 阻断发布。
  - 输出 `docs/CONSISTENCY-REPORT.md`（一致性报告，基线 §13 提到"一致性报告"，属 docs 交付物之一；归属与命名以 Lead 评审结论为准，若基线未列则该文件为内部交付件）。
- **前置依赖**：TASK-059
- **修改文件**：
  - `docs/TASK-PLAN.md`（修改：与实现/其他文档对齐的偏差）
  - `docs/CONSISTENCY-REPORT.md`（新增：一致性报告）
  - `docs/_review/review-*.md`（只读输入：并行审查报告，不作为交付物）
  - `README.md`、`docs/DEVELOPMENT.md`（修改：由本任务负责的通用文档）
- **验收标准**：
  - [ ] 基线 §15 的 12 项核验全部执行并逐项给出 PASS/差异结论；一致性报告落盘。
  - [ ] 可自动化核验项（错误码/IPC/路由/版本/端口/路径）通过脚本比对零差异。
  - [ ] 发现的文档差异全部登记（含责任人与状态），P0 级差异（影响交付/安全/红线）关闭率 100%。
  - [ ] `docs/_review/review-*.md` 中 P0/P1 问题逐条复验，关闭率 100%（P2/P3 已登记或延后经 Lead 书面批准）。
  - [ ] 本文 §10 状态总表与实际任务状态一致；§4 用例编号与 TEST-PLAN.md 一致。
  - [ ] 产品红线在 PRD/SECURITY/ELECTRON/ARCHITECTURE 中均有明确表述且无违规功能描述（逐项核对）。
  - [ ] 未擅自修改基线；基线冲突项均以 ADR 登记。
- **测试用例**：
  - `IT-DOC-001` — 基线 §15 一致性自动核验（错误码/IPC/路由/版本/端口）。
  - `IT-DOC-002` — 任务字段完整性与 TASK ID/依赖一致性检查（脚本解析本文）。
- **当前状态**：DONE（2026-12-03；证据见 docs/CONSISTENCY-REPORT.md）

---

### TASK-061 CHANGELOG 与版本发布说明

> Sprint 4 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-061
- **任务名称**：CHANGELOG 与版本发布说明
- **任务 ID 说明**：同一版本内不重复编号，本条为 TASK-061 正式任务卡。
- **需求描述**：编写 `CHANGELOG.md`（Keep a Changelog 格式，版本 `0.1.0`，含 Added/Changed/Fixed/Security/Known Issues/Upgrade Notes），并与 README、发布说明、安装包说明保持一致；不改写历史、不虚构未完成功能。对应基线 §11、PRD 关联文档。
- **技术实现**：
  - `CHANGELOG.md`：顶部说明 Keep a Changelog 与语义化版本；`[0.1.0] - 2026-11-30`（日期以实际发布日为准，发布前更新）；分类条目对齐实际交付（18 项能力 → 简明功能列表）；Security 段包含密钥存储、未签名说明、红线声明；Known Issues 来自 TASK-059；Upgrade Notes 说明 V0.1 首版与数据保留策略。
  - 只记录已交付内容（以 TASK-063 验收结论为准），不得把计划项写成已完成。
  - 与 README 版本号/链接一致；发布说明（GitHub Release 或内部发布文档）从 CHANGELOG 摘取。
- **前置依赖**：TASK-058、TASK-059
- **修改文件**：
  - `CHANGELOG.md`（新增）
  - `README.md`（修改：链接 CHANGELOG）
- **验收标准**：
  - [ ] `CHANGELOG.md` 遵循 Keep a Changelog 结构，`0.1.0` 段含 Added/Changed/Fixed/Security/Known Issues/Upgrade Notes。
  - [ ] 功能条目与 V0.1 实际交付一致（与 TASK-063 验收清单交叉核对，无未交付项、无遗漏关键项）。
  - [ ] Security 段含"Key 仅存 CredMan/DPAPI""安装包未签名（ADR-011）""产品红线"说明。
  - [ ] Known Issues 与 TASK-059 清单一致；Upgrade Notes 说明数据保留与回滚方式。
  - [ ] 版本号/日期与三处版本一致（0.1.0），README 链接可达。
  - [ ] 未把计划能力（模拟面试流程/RAG/云同步等）写成已交付。
- **测试用例**：
  - `IT-DOC-003` — CHANGELOG 结构/版本/条目与交付清单一致性检查。
- **当前状态**：DONE（2026-12-03；产物见仓库根 CHANGELOG.md）

---

### TASK-062 用户使用说明与安装包内说明

> Sprint 4 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-062
- **任务名称**：用户使用说明与安装包内说明
- **需求描述**：编写面向最终用户的使用说明：安装（含未签名 SmartScreen 处理）、授权前置声明、产品红线、首次配置（供应商/模型/Key）、问答/悬浮窗/快捷键/历史使用、数据与隐私（本地存储、卸载保留）、常见问题与故障排查（日志/端口/凭据降级）；并随安装包提供可读的说明文件。对应 PRD §2.1/§2.6、基线 §9.10/§11。
- **技术实现**：
  - 用户说明位置（避免擅自扩充交付文档清单）：`README.md` 的"用户指南"章节 + 安装包内 `resources/使用说明.txt`（electron-builder `extraResources`/`extraFiles` 配置，安装后可见）；若 Lead 评审同意新增 `docs/USER-GUIDE.md`，再纳入 docs 并同步基线 §13/§15（不在本任务私自新增）。
  - 内容要点：授权声明（必须获得面试方/考试方明确授权、笔试仅限已结束复盘/获授权训练、禁止用于进行中的受限考试）；红线（不隐藏使用/不规避监考/不截屏 OCR/不注入进程/不阅后即焚）；安装步骤与 SmartScreen 说明；首次配置三步；快捷键默认值；数据目录与卸载保留；未签名事实与校验和；隐私（Key 存 CredMan/DPAPI、日志默认不含内容）；常见问题（端口占用 18765–18774、凭据降级、日志路径）。
  - 文案一致性：与 AboutView/授权提示条/DEPLOYMENT.md 的表述一致，不出现夸大/保证通过面试等违规表述。
- **前置依赖**：TASK-058、TASK-060
- **修改文件**：
  - `README.md`（修改：用户指南章节）
  - `apps/desktop/electron-builder.yml`（修改：`extraFiles`/`extraResources` 打包用户说明）
  - `apps/desktop/resources/使用说明.txt`（新增，安装包内）
  - `docs/USER-GUIDE.md`（可选新增，需 Lead 批准并同步基线）
- **验收标准**：
  - [ ] 用户说明覆盖：授权声明、红线、安装（SmartScreen）、首次配置、问答/悬浮窗/快捷键、数据与隐私、卸载保留、常见问题。
  - [ ] 授权声明与红线表述与 PRD §2.1/§2.6 一致，无"保证通过面试/考试""隐藏使用"等违规表述。
  - [ ] 安装包内存在可读的说明文件（安装后可在安装目录找到），内容与 README 用户章节一致。
  - [ ] 未签名事实与 SmartScreen 处理路径写明；提供安装包校验和验证方法。
  - [ ] 数据目录路径 `%APPDATA%\InterviewCopilot`、日志路径、端口 18765（回退 18766–18774）与实现一致。
  - [ ] 说明中的截图/路径为真实环境产生（不得使用虚构截图或声称已验证未验证内容）。
- **测试用例**：
  - `IT-DOC-004` — 用户说明覆盖项检查（授权/红线/SmartScreen/数据保留/FAQ）。
  - `E2E-USER-001` — 安装后授权声明与红线在应用内可见（关于页/提示条）+ 安装包内说明文件存在。
- **当前状态**：DONE（2026-12-03；产物见 README「用户指南」与安装包内 `使用说明.txt`）

---

### TASK-063 V0.1 端到端验收（基线 §11 冒烟清单）

> Sprint 4 ｜ 预估 1d ｜ 优先级 P0

- **任务 ID**：TASK-063
- **任务名称**：V0.1 端到端验收（基线 §11 冒烟清单）
- **需求描述**：按基线 §11 验收冒烟清单执行 V0.1 端到端验收："安装 → 启动 → 主窗口显示 → `/health` UP → DB 迁移成功 → 配置供应商 Key → 提问流式回答 → 复制 → 历史持久化 → 悬浮窗/快捷键 → 退出无残留进程 → 卸载保留数据"，逐项留证并给出 V0.1 是否可发布结论。对应基线 §11、PRD FR-018。
- **技术实现**：
  - 环境：Windows 11（基线 §1 实测机）为主；Win10 21H2 若可得则补测（不可得标注"未实测"并登记风险）。
  - 执行步骤与证据：安装包校验和 → 安装 → 启动（截图）→ `/health` 响应（截图/文本）→ DB 表与种子（sqlite 查询结果）→ 配置真实/测试供应商 Key（**不得截图 Key 明文**；验证后轮换）→ 提问流式（截图/录屏）→ 复制校验 → 历史重启后仍在 → 悬浮窗/快捷键（录屏）→ 退出后 `tasklist` 无残留 → 卸载后数据目录保留 → 重装恢复。
  - 红线核验：窗口常显产品名/AI 辅助标识、无 `setContentProtection`、无截屏/OCR/进程注入、无"阅后即焚"类功能（静态检索 + 运行时观察）。
  - 结论：逐项 PASS/FAIL；任一 FAIL 则 V0.1 不可发布，登记阻断并回退到修复任务（保持 `IN_PROGRESS`，不得强行通过）。
- **前置依赖**：TASK-058、TASK-059、TASK-060、TASK-061、TASK-062
- **修改文件**：
  - 本文件 `docs/TASK-PLAN.md`（修改：§10 状态总表最终状态、§12 风险更新）
  - `docs/DEPLOYMENT.md`（修改：验收记录引用/发布检查单结果，如需要）
  - 验收证据作为任务报告附件（截图/录屏/文本），不提交大文件到仓库
- **验收标准**：
  - [ ] 基线 §11 冒烟清单 12 个环节逐项 PASS，证据（命令输出/截图/日志片段）齐全且不含 Key 明文。
  - [ ] `/api/v1/health` 返回 200、`status=UP`、`db=UP`；7 张表与种子数据存在。
  - [ ] 真实问答流式回答、复制、历史持久化、悬浮窗、快捷键全部通过。
  - [ ] 退出后无残留进程；卸载后 `%APPDATA%\InterviewCopilot` 保留且重装可恢复。
  - [ ] 产品红线核验通过（常显标识/无 contentProtection/无截屏 OCR/无隐藏能力）。
  - [ ] Win10 21H2 未测得则明确标注"未实测（风险已登记）"，不得虚构。
  - [ ] 给出明确的"V0.1 可发布/不可发布"结论与依据；不可发布时列出全部阻断项。
- **测试用例**：
  - `E2E-ACCEPT-003` — 基线 §11 冒烟清单全链路（V0.1 验收）。
  - `E2E-ACCEPT-004` — 产品红线与授权声明运行时核验（常显标识/无 contentProtection/无截屏能力）。
- **当前状态**：DONE（2026-12-03；验收记录见 docs/reports/ACCEPTANCE-0.1.0.md，结论 PASS）

---

### TASK-064 发布检查单、交付归档与已知问题清单

> Sprint 4 ｜ 预估 0.5d ｜ 优先级 P0

- **任务 ID**：TASK-064
- **任务名称**：发布检查单、交付归档与已知问题清单
- **需求描述**：整理发布检查单并执行：版本/产物/校验和、文档交付清单、已知问题清单、安全与红线复核、验收记录归档；打 tag `v0.1.0`，形成交付归档与最终任务报告。对应基线 §11/§13/§15。
- **技术实现**：
  - 发布检查单：版本 0.1.0 三处一致、安装包命名与校验和、CHANGELOG/用户说明/一致性报告就绪、已知问题清单（来自 TASK-059/061）、文档清单完整（基线 §13 的 12 份 + 一致性报告）、红线复核结论、Win10 覆盖状态。
  - 归档：`git tag -a v0.1.0`；构建产物与校验和清单保存到交付目录（`dist/` 不入库，另存交付归档位置由 Lead 指定）；任务报告归档；审查报告（`docs/_review/review-*.md`）P0/P1 关闭率 100% 的核对结论一并归档。
  - 已知问题清单：ID/等级/现象/影响/规避/计划修复版本；P2/P3 不得静默。
  - 最终报告：V0.1 交付范围、验收结论、风险剩余项（引用 §12）、后续版本建议（V0.2 模拟面试、V0.3 RAG 等，明确不在 V0.1）。
- **前置依赖**：TASK-063
- **修改文件**：
  - 本文件 `docs/TASK-PLAN.md`（修改：§10 全部任务最终状态、§13 变更记录）
  - `docs/CONSISTENCY-REPORT.md`（修改：最终交付清单归档信息，如需要）
  - 发布检查单与已知问题清单（作为任务报告附件或 `docs/` 内部交付件，归属由 Lead 评审决定）
- **验收标准**：
  - [ ] 发布检查单逐项勾选完成，无未解释的跳过项。
  - [ ] `git tag v0.1.0`（或 Lead 指定的 tag 规范）创建；安装包与 SHA-256 校验和归档。
  - [ ] 已知问题清单完整（等级/影响/规避/计划），与 TASK-059/061 一致。
  - [ ] 文档交付清单完整（基线 §13 的 12 份 + 一致性报告），路径与状态明确。
  - [ ] 安全与红线复核结论明确（Key 存储、无明文、CSP/沙箱、无 contentProtection、未签名说明）。
  - [ ] 审查报告（`docs/_review/review-*.md`）P0/P1 关闭率 100%，P2/P3 与已知问题清单逐条对应；无未解释的遗留 P0/P1。
  - [ ] 最终任务报告含 V0.1 交付范围、验收结论、剩余风险与后续版本建议；§10 状态全部为 `DONE` 或明确登记的非交付项。
- **测试用例**：
  - `IT-BUILD-004` — 产物完整性/校验和/归档清单检查。
  - `IT-DOC-005` — 交付文档清单与已知问题清单完整性检查。
- **当前状态**：DONE（2026-12-03；最终报告见 docs/reports/FINAL-REPORT-0.1.0.md）

---

## 10. 任务状态总表

> **说明**：本表为 V0.1 任务状态的唯一汇总入口。任何任务状态变更必须同时更新本表与对应任务卡；禁止在未完成 DoD 时标记 `DONE`。
>
> **当前进度（2026-12-03）**：Sprint 0-3 完成 + Sprint 4 已启动（TASK-057 打包流水线）；安装包已产出。

### 10.1 Sprint 0（TASK-001–TASK-014）

| ID | 任务名称 | 依赖 | 预估 | 需求 | 状态 |
|---|---|---|---|---|---|
| TASK-001 | 仓库初始化与 Monorepo 目录骨架（git init、目录、.gitignore/.editorconfig、README） | — | 1d | FR-001 | DONE |
| TASK-002 | 工程规范与协作约定（分支模型、提交规范、审查清单、文档索引） | TASK-001 | 0.5d | FR-001 | DONE |
| TASK-003 | 根工作区与依赖锁定（npm workspaces、engines、.nvmrc、lock） | TASK-001 | 0.5d | FR-001 | DONE |
| TASK-004 | 环境自检脚本 `scripts/check-env.ps1` | TASK-001 | 0.5d | FR-001 | DONE |
| TASK-005 | 后端 Maven 骨架 + Spring Boot 启动 + `/health` | TASK-003 | 1d | FR-004 | DONE |
| TASK-006 | 后端统一基础设施（ApiResponse/ErrorCode/异常处理/traceId/日志） | TASK-005 | 1d | FR-004 | DONE |
| TASK-007 | SQLite + Flyway V1/V2 + MyBatis 接入 + 迁移测试 | TASK-006 | 1.5d | FR-005、FR-006 | DONE |
| TASK-008 | 本地令牌安全过滤器 + CORS | TASK-005 | 0.5d | FR-004 | DONE |
| TASK-009 | Electron + Vue3 工程骨架（electron-vite、主窗口、preload 契约） | TASK-003 | 1.5d | FR-002 | DONE |
| TASK-010 | 前端基础（Element Plus + Tailwind + 路由 + 布局 + 主题） | TASK-009 | 1d | FR-003 | DONE |
| TASK-011 | Electron 托管 Java 服务（端口/令牌/启动/健康检查/优雅退出/崩溃恢复） | TASK-005、TASK-008、TASK-009 | 1.5d | FR-007 | DONE |
| TASK-012 | 打包骨架（jar/JRE 构建脚本、electron-builder 配置、首次安装包） | TASK-011 | 1.5d | FR-018 | DONE |
| TASK-013 | 冒烟脚本 `scripts/smoke.ps1` 与 `scripts/verify.ps1` | TASK-011 | 0.5d | FR-001、FR-018 | DONE |
| TASK-014 | Sprint 0 验收（安装→启动→健康→迁移→退出全链路） | TASK-001–TASK-013 | 0.5d | FR-001–FR-007、FR-018 | DONE |

### 10.2 Sprint 1（TASK-015–TASK-028）

| ID | 任务名称 | 依赖 | 预估 | 需求 | 状态 |
|---|---|---|---|---|---|
| TASK-015 | 凭据服务与 Windows Credential Manager 接入（JNA） | TASK-007 | 1.5d | FR-010 | DONE |
| TASK-016 | 凭据 DPAPI 降级、启动自检与掩码/脱敏 | TASK-015 | 1d | FR-010 | DONE |
| TASK-017 | 供应商 CRUD 服务与 REST 端点（凭据联动） | TASK-015、TASK-008 | 1.5d | FR-009、FR-010 | DONE |
| TASK-018 | 模型 CRUD、模型同步与聚合端点 | TASK-017 | 1.5d | FR-009 | DONE |
| TASK-019 | AI 适配器接口与运行时装配 | TASK-006、TASK-015 | 1.5d | FR-008 | DONE |
| TASK-020 | OpenAI 兼容协议适配器（OpenAI/DeepSeek/自定义） | TASK-019 | 1.5d | FR-008 | DONE |
| TASK-021 | Anthropic 协议适配器 | TASK-019 | 1d | FR-008 | DONE |
| TASK-022 | Gemini 协议适配器 | TASK-019 | 1d | FR-008 | DONE |
| TASK-023 | 供应商连通性测试与模型列表探针 | TASK-017、TASK-020、TASK-021、TASK-022 | 1d | FR-009 | DONE |
| TASK-024 | 提示词模板、上下文装配与 Token 估算 | TASK-007、TASK-019 | 1.5d | FR-011 | DONE |
| TASK-025 | 设置服务与默认设置项校验 | TASK-007 | 1d | FR-009 | DONE |
| TASK-026 | 会话/消息服务与 REST 端点 | TASK-007、TASK-025 | 1.5d | FR-011、FR-015 | DONE |
| TASK-027 | SSE 流式问答服务端（事件协议/心跳/取消/用量） | TASK-019、TASK-020、TASK-021、TASK-022、TASK-024、TASK-026 | 2d | FR-011、FR-012 | DONE |
| TASK-028 | AI 适配器与 SSE 服务端集成测试（HttpServer 桩） | TASK-023、TASK-027 | 1d | FR-008、FR-012 | DONE |

### 10.3 Sprint 2（TASK-029–TASK-042）

| ID | 任务名称 | 依赖 | 预估 | 需求 | 状态 |
|---|---|---|---|---|---|
| TASK-029 | 前端 HTTP 客户端与 SSE 解析器 | TASK-010、TASK-027 | 1d | FR-012 | DONE |
| TASK-030 | 流式问答状态机与问答页主界面（useSseChat/ChatView） | TASK-029 | 1.5d | FR-011、FR-012 | DONE |
| TASK-031 | Markdown 渲染、代码高亮与 XSS 清洗 | TASK-030 | 1d | FR-016 | DONE |
| TASK-032 | 答案复制（主/降级通道）与操作反馈 | TASK-030 | 0.5d | FR-017 | DONE |
| TASK-033 | 历史会话列表与搜索 | TASK-026、TASK-030 | 1d | FR-015 | DONE |
| TASK-034 | 会话置顶/归档/改名/删除/清空 | TASK-033 | 1d | FR-015 | DONE |
| TASK-035 | 消息增量加载、自动滚动与"回到底部" | TASK-030 | 0.5d | FR-011 | DONE |
| TASK-036 | 统一错误处理与中文文案映射 | TASK-029、TASK-026 | 1d | FR-011、FR-012 | DONE |
| TASK-037 | 设置页与设置读写 UI | TASK-025、TASK-010 | 1d | FR-009 | DONE |
| TASK-038 | 模型选择器与默认模型联动 | TASK-030、TASK-018 | 1d | FR-009、FR-011 | DONE |
| TASK-039 | 会话自动标题与会话创建流程 | TASK-030、TASK-026 | 0.5d | FR-011、FR-015 | DONE |
| TASK-040 | 前端单元测试与覆盖率门禁 | TASK-030、TASK-031、TASK-033、TASK-036 | 1d | FR-001、FR-011 | DONE |
| TASK-041 | 前端关键组件测试（空态/错误态/交互） | TASK-030、TASK-031、TASK-033、TASK-038 | 1d | FR-003、FR-011 | DONE |
| TASK-042 | Electron E2E 基础设施与关键链路用例（Playwright） | TASK-011、TASK-030、TASK-033 | 1.5d | FR-002、FR-007、FR-011 | DONE |

### 10.4 Sprint 3（TASK-043–TASK-056）

| ID | 任务名称 | 依赖 | 预估 | 需求 | 状态 |
|---|---|---|---|---|---|
| TASK-043 | 悬浮窗窗口实现（frameless/置顶/尺寸约束/拖拽/隐藏持久化） | TASK-011、TASK-010 | 1.5d | FR-013 | DONE |
| TASK-044 | 悬浮窗页面与问答复用（FloatingView） | TASK-043、TASK-030 | 1d | FR-013 | DONE |
| TASK-045 | 全局快捷键注册与触发事件 | TASK-011、TASK-043 | 1d | FR-014 | DONE |
| TASK-046 | 快捷键查看/修改与冲突处理 UI | TASK-045、TASK-037 | 1d | FR-014 | DONE |
| TASK-047 | 系统托盘（菜单/显示主窗口/显示悬浮窗/退出） | TASK-011、TASK-043 | 0.5d | FR-002 | DONE |
| TASK-048 | 主题切换（system/light/dark 与 tokens 持久化） | TASK-010、TASK-037 | 1d | FR-003 | DONE |
| TASK-049 | 供应商与模型管理 UI（CRUD/测试/同步/Key 掩码） | TASK-017、TASK-018、TASK-023、TASK-037 | 2d | FR-009、FR-010 | DONE |
| TASK-050 | 设置页完善与关于页（透明度/置顶/隐私/数据目录/日志/版本） | TASK-037、TASK-047、TASK-048 | 1.5d | FR-003、FR-013 | DONE |
| TASK-051 | 悬浮窗透明度与置顶 IPC 落地 | TASK-043、TASK-011 | 0.5d | FR-013 | DONE |
| TASK-052 | 主窗口自绘标题栏、启动画面与状态提示打磨 | TASK-009、TASK-011 | 1d | FR-002 | DONE |
| TASK-053 | 流式渲染与交互体验优化（批量 flush/节流/回到底部） | TASK-030、TASK-031、TASK-035 | 1d | FR-012 | DONE |
| TASK-054 | 前端资源与启动性能优化 | TASK-010、TASK-030、TASK-042 | 1d | FR-003 | DONE |
| TASK-055 | 空态、引导态与离线可用性完善 | TASK-037、TASK-049、TASK-050 | 1d | FR-003 | DONE |
| TASK-056 | Sprint 3 集成自测与缺陷修复 | TASK-042、TASK-043–TASK-055 | 1.5d | FR-013、FR-014 | DONE |

### 10.5 Sprint 4（TASK-057–TASK-064）

| ID | 任务名称 | 依赖 | 预估 | 需求 | 状态 |
|---|---|---|---|---|---|
| TASK-057 | 完整构建流水线与版本一致性校验 | TASK-012、TASK-056 | 1d | FR-018 | DONE |
| TASK-058 | 安装/卸载/升级回滚验证与 SmartScreen 说明落地 | TASK-057 | 1.5d | FR-018 | DONE |
| TASK-059 | 测试收口（覆盖率、测试报告、缺陷登记） | TASK-028、TASK-042、TASK-056 | 1.5d | FR-001、FR-018 | DONE |
| TASK-060 | 文档终稿与跨文档一致性检查 | TASK-059 | 1.5d | FR-001 | DONE |
| TASK-061 | CHANGELOG 与版本发布说明 | TASK-058、TASK-059 | 0.5d | FR-001 | DONE |
| TASK-062 | 用户使用说明与安装包内说明 | TASK-058、TASK-060 | 1d | FR-018 | DONE |
| TASK-063 | V0.1 端到端验收（基线 §11 冒烟清单） | TASK-058、TASK-059、TASK-060、TASK-061、TASK-062 | 1d | 全部 | DONE |
| TASK-064 | 发布检查单、交付归档与已知问题清单 | TASK-063 | 0.5d | FR-018 | DONE |

### 10.6 状态汇总

| 状态 | 数量 | 说明 |
|---|---|---|
| `TODO` | 0 | 无（Sprint 0–4 全部完成） |
| `IN_PROGRESS` | 0 | — |
| `BLOCKED` | 0 | — |
| `DONE` | 64 | Sprint 0–4 全部完成（V0.1 交付） |
| **合计** | **64** | 与基线 §12 任务范围一致（001–064，无缺号、无越界） |

---

## 11. 执行约定

### 11.1 任务完成报告模板

每个任务合并前，责任人必须在任务卡/PR 描述中按下面模板提交报告；缺项视为未完成 DoD（§1.4）。

```markdown
## TASK-0xx 完成报告

### 1. 完成了什么
- （一句话结论 + 关键实现点，逐条列出）

### 2. 修改文件
| 文件 | 类型（新增/修改/删除） | 说明 |
|---|---|---|
| `path/to/file` | 新增 | ... |

### 3. 功能
- 实现了哪些用户可见/接口可见行为；与任务卡"需求描述"的对应关系（覆盖/未覆盖及原因）

### 4. 测试
- 执行命令与结果：`npm run test:server` / `npm run test:desktop` / `npm run test:e2e` / `npm run verify`
- 用例：`UT-xxx-001`（通过）、`IT-xxx-001`（通过）、`E2E-xxx-001`（通过/未执行原因）
- 覆盖率：前端 xx% / 后端 xx%（与门槛对比）

### 5. 结果
- 验收标准逐条勾选结果（复述任务卡验收项 → PASS/FAIL + 证据位置）
- 证据：日志片段路径、截图/录屏名、curl 输出、校验和

### 6. 遗留
- 未完成/延后项（关联任务号或 §12 风险编号）、已知限制、技术债；无则写"无"

### 7. 下一步
- 依赖此任务的下游任务开工建议、需要 Lead/其他角色配合的事项、评审关注点
```

**报告要求**：① 不得把"计划做"写成"已完成"；② 测试结果必须是实际执行的输出（失败/未执行要如实写明原因）；③ 涉及安全/Electron/打包的任务必须附静态检查或实机证据；④ 截图/日志中不得出现真实 API Key。

### 11.2 阻塞升级规则

| 级别 | 触发条件 | 处理人 | 时限 | 动作 |
|---|---|---|---|---|
| L1 自解决 | 技术细节/环境小问题 | 任务责任人 | ≤30 分钟 | 自查基线/文档/日志；仍无法定位则升级 L2 |
| L2 组内协同 | 依赖接口不清、联调失败、测试环境问题 | 任务责任人 + 相关任务责任人/结对 | ≤2 小时 | 结对排查；形成临时方案并记录 |
| L3 Lead 介入 | 跨任务/跨 Sprint 阻塞、需求歧义、评审未通过 | Lead | ≤4 小时（当日） | Lead 决策：调整依赖/补人/缩减范围（须登记 §13） |
| L4 立即升级 | 产品红线风险、基线冲突、安全/数据风险、发布阻断 | Lead + 产品负责人 | 立即 | **停止相关实现**；红线问题回滚；按 §1.5 走 ADR/变更流程 |

**规则**：

1. 任务转 `BLOCKED` 时必须写明：阻塞原因、阻塞方（人/系统/上游）、解除条件、预计解除时间、已尝试方案、临时规避；信息不全不得标记 `BLOCKED`（视为仍在 `IN_PROGRESS`）。
2. `BLOCKED` 超过 1 个工作日未解除，必须在站会升级到 L3；超过 2 个工作日未解除，Lead 必须给出范围/排期决策（可能影响关键路径）。
3. 依赖未就绪时不得"先写代码等依赖"（除 Lead 批准的契约先行），否则返工成本由责任人承担并在报告中说明。
4. 发现产品红线相关需求/实现，**不讨论可行性，直接 L4 升级并停止**；不得以"只是内部测试"为由保留代码。
5. 所有 L3/L4 升级结论记入 §13 变更记录与 §12 风险登记表。

### 11.3 代码审查清单

审查人（非作者）逐项核对，全部通过方可合并；任一"否"必须给出修改意见或登记为后续任务。

**A. 功能与验收**

- [ ] 改动范围与任务卡"需求描述/修改文件"一致，无未声明的范围扩张。
- [ ] 任务卡验收标准可逐条追溯（报告中有证据）。
- [ ] 异常路径（空值/越界/超时/取消/网络失败）已处理，无静默失败。
- [ ] 用户可见文案为中文、无错别字；错误提示含错误码与可操作入口。

**B. 基线一致性（强制）**

- [ ] 端口 18765（回退 18766–18774）、`/api/v1`、`X-ICP-Token`、`ICP_*` 环境变量与基线逐字一致。
- [ ] 表名/列名/迁移文件名/索引、错误码枚举、SSE 事件名、IPC 通道名、路由、快捷键默认值、设置键名未擅自新增或改名；新增项已登记文档与 ADR。
- [ ] 依赖版本未擅自升级（TS 5.9.3、Tailwind 3.4.19、ESLint 9.39.5、Boot 3.5.16、Flyway 11.7.2、MyBatis 3.0.5、JDK 21）。
- [ ] 未引入 pnpm、未引入需本地编译的原生模块、未引入来源不明的依赖。

**C. 安全与产品红线（强制）**

- [ ] 无 API Key 明文出现在代码/日志/响应/DB/测试快照中（`rg` 检查 `sk-`、`Bearer `、真实 Key）。
- [ ] 渲染层：`contextIsolation/nodeIntegration/sandbox/webviewTag/webSecurity` 配置未被放宽；preload 未新增白名单外暴露。
- [ ] CSP、导航拦截、`window.open` 拦截未被削弱；无远程脚本/远程页面。
- [ ] AI 输出经 DOMPurify 清洗后渲染；无 `v-html` 直接渲染未清洗内容。
- [ ] **不存在** `setContentProtection`、截屏/OCR/进程注入/键鼠模拟/窗口隐藏/标题伪装/阅后即焚类代码或依赖（红线 R-01–R-06）。
- [ ] 日志脱敏生效（`sk-`/`Bearer`/`x-api-key`）；`privacy.logPromptContent=false` 时无提示词内容落日志。

**D. 测试**

- [ ] 新增/修改逻辑有对应 UT/IT/E2E 用例，用例 ID 与本文 §4 规则一致且已在 TEST-PLAN.md 登记。
- [ ] 测试断言有效（非"只跑不校验"），失败信息可定位。
- [ ] 无 flaky 测试；无依赖真实外网/真实 Key 的自动化用例（除非任务卡明确要求且已标注手工）。

**E. 代码质量**

- [ ] 命名清晰、职责单一；无重复实现（可复用公共组件/工具）。
- [ ] `TODO/FIXME` 均带任务号；无未登记的临时调试代码/`console.log` 残留。
- [ ] 无魔法数字（端口/尺寸/超时/阈值使用常量或配置）。
- [ ] `npm run lint`、类型检查、格式检查 0 error。

**F. 文档与提交**

- [ ] 受影响的交付文档已同步（API/ELECTRON/SECURITY/DATABASE/DEVELOPMENT/DEPLOYMENT 等）。
- [ ] 提交信息符合 Conventional Commits，footer 含 `Refs: TASK-0xx`。
- [ ] 无敏感文件/构建产物/大文件被提交；`git diff` 已自查。

### 11.4 提交与分支约定（摘要，完整规则见 `CONTRIBUTING.md`）

1. 分支：`feat/TASK-0xx-<slug>`、`fix/TASK-0xx-<slug>`、`chore/TASK-0xx-<slug>`；`main` 禁止直接推送。
2. 提交：`<type>(<scope>): <subject>`，footer `Refs: TASK-0xx`；一个提交只做一件事；破坏性变更写 `BREAKING CHANGE:`。
3. 合并：至少 1 名非作者审查通过 + `npm run verify` 通过 + 任务 DoD 齐全；合并方式遵循 `CONTRIBUTING.md`。
4. 任务状态：合并后由责任人更新任务卡与 §10 状态表，并在任务报告中附合并提交哈希。

---

## 12. 风险登记表

> 评分：概率/影响均为 高/中/低；"关联"列引用基线 ADR、实测环境事实或任务号。风险按月复核，Sprint 评审时必须更新状态。

### 12.1 技术与工程风险

| ID | 风险 | 概率 | 影响 | 缓解措施 | 触发信号 | 关联 |
|---|---|---|---|---|---|---|
| R-01 | **jlink 裁剪后运行时缺模块**（如 `java.net.http`/SSL/TLS 相关），内置 JRE 无法启动 jar | 中 | 高 | 严格按基线 §11 模块清单构建 + "内置 java 启动 jar + `/health` 200"验证（TASK-012）；失败回退完整 JRE 并记录体积/原因（ADR-010），不得静默替换 | jlink 构建成功但内置 java 启动失败；或 TASK-057 干净构建失败 | ADR-010、TASK-012/057 |
| R-02 | SQLite 单写者竞态：并发写导致 `SQLITE_BUSY`/锁等待 | 中 | 中 | Hikari `maximum-pool-size=1`、WAL、`busy_timeout=5000`、`synchronous=NORMAL`（ADR-009/014）；禁止长事务；迁移测试覆盖并发场景（TASK-007/026） | 日志出现 `SQLITE_BUSY`、请求 503 `COMMON_DB_BUSY` 增多 | ADR-009/014、TASK-007 |
| R-03 | CredMan 不可用/权限受限导致 Key 无法保存 | 中 | 高 | 启动探测不阻塞（TASK-016）；DPAPI 降级（需用户确认）+ 设置页明示；错误码 `CONFIG_CREDENTIAL_WRITE_FAILED`/`CONFIG_KEY_UNAVAILABLE` 可读 | TASK-015/016 实机测试失败；用户报"保存 Key 失败" | ADR-006、TASK-015/016 |
| R-04 | 三家 AI 供应商协议差异/变更（流式字段、usage、错误体）导致适配器解析失败 | 高 | 中 | 适配器隔离在三协议实现内；统一事件归一化（TASK-019）；`HttpServer` 桩覆盖异常变体（TASK-028）；错误映射到稳定错误码；接入新供应商走 AI-INTEGRATION 指南 | 真实 Key 联调时 `AI_PROVIDER_BAD_RESPONSE` 增多 | TASK-020/021/022/028 |
| R-05 | SSE 长连接/取消路径资源泄漏（悬挂线程、上游未关闭） | 中 | 高 | `SseEmitter` 完成/超时/错误回调统一取消；`CancellationToken` 注册表（TASK-019）；集成测试包含断开/取消场景并断言无悬挂（TASK-028） | 内存/线程数持续增长；退出时进程残留 | TASK-019/027/028 |
| R-06 | Electron 45 / electron-vite 6 / Vite 8 组合的 API 变动或打包异常 | 中 | 中 | 版本精确锁定（基线 §2.1）；TASK-009/011 早期打通 dev/生产两条路径；问题记录到 DEVELOPMENT 常见问题 | `electron-vite dev` 启动失败、打包后白屏 | 基线 §2.1、TASK-009/012 |
| R-07 | Playwright Electron E2E 不稳定（启动慢、窗口时序、CI 环境差异） | 中 | 中 | 独立数据目录、等待后端 READY 的 fixture、串行执行、失败留 trace（TASK-042）；flaky 用例隔离并修复（TASK-059） | E2E 偶发超时/失败率上升 | TASK-042/059 |
| R-08 | **未签名安装包触发 SmartScreen**，用户安装受阻/被误判为风险 | 高 | 中 | 属预期（ADR-011）：DEPLOYMENT 与用户说明写明提示与处理路径；提供 SHA-256 校验和；不宣称"已签名"（TASK-058/061/062） | 安装时出现"Windows 已保护你的电脑" | ADR-011、TASK-058/062 |
| R-09 | 安装包体积过大（Electron + 完整 JRE）影响分发 | 中 | 低 | jlink 裁剪（ADR-010）+ 前端体积预算（TASK-054）；体积记录并对比；超预算评估依赖裁剪 | 安装包显著超预算/下载困难 | ADR-010、TASK-054/057 |
| R-10 | 打包资源下载失败（Electron/NSIS/winCodeSign 依赖网络与符号链接权限） | 中 | 中 | 固定 electron-builder 版本与下载缓存；网络问题用镜像/代理缓解（记录于 DEVELOPMENT §9）；符号链接失败按基线 §11 处理（开发者模式或 `signAndEditExecutable=false`） | `npm run build:installer` 卡在下载/符号链接报错 | 基线 §11、TASK-012 |

### 12.2 环境与平台风险

| ID | 风险 | 概率 | 影响 | 缓解措施 | 触发信号 | 关联 |
|---|---|---|---|---|---|---|
| R-11 | **本机无 pnpm**：误用 pnpm 命令导致 lock/依赖不一致 | 低 | 中 | 统一用 npm workspaces（ADR-001）；文档/脚本只写 npm；`check-env.ps1` 提示 pnpm 未安装属预期（TASK-004）；CI 用 `npm ci`（TASK-003） | `pnpm-lock.yaml` 出现在仓库、`npm ci` 失败 | ADR-001、TASK-003/004 |
| R-12 | **本机无 VS Build Tools/Windows SDK**：引入需本地编译的 Node 原生模块导致安装失败 | 中 | 高 | 依赖白名单管控（基线 §2.1）；不安装 `@swc/core`；JNA 自带 win32 原生库（ADR-006）；`check-env.ps1` 将 VS BT 缺失标为预期 WARN；评审清单强制检查 | `npm ci` 出现 gyp/编译错误 | 基线 §1/§2.1、TASK-003/004 |
| R-13 | **Win10 21H2 兼容性未实测**（实测环境为 Win11 10.0.26300） | 中 | 中 | PRD 列为兼容目标；TASK-058 在可得环境补测；不可得则明确标注"未实测"并登记风险，不对外宣称已验证 | 无 Win10 测试环境或实测发现问题 | 基线 §1、TASK-058/063 |
| R-14 | 磁盘/内存不足（C 盘剩余 43 GB，构建占用 3–5 GB） | 低 | 中 | `check-env.ps1` 检查磁盘阈值；构建产物集中在 `dist/`/`build/` 并可清理；文档记录清理方式 | 构建时磁盘写满/`ENOSPC` | 基线 §1、TASK-004 |
| R-15 | PowerShell 5.1 兼容性：脚本使用 pwsh 7 语法在目标机失败 | 中 | 中 | 脚本统一以 Windows PowerShell 5.1 语法编写并实测（TASK-004/013）；避免 `??`/三元/PS7 专属 cmdlet | 用户执行脚本报语法错误 | TASK-004/013 |

### 12.3 进度与协作风险

| ID | 风险 | 概率 | 影响 | 缓解措施 | 触发信号 | 关联 |
|---|---|---|---|---|---|---|
| R-16 | **Sprint 1 工作量偏大**（19 人日，含 3 个适配器 + SSE 服务端），可能推迟关键路径 | 高 | 高 | 三适配器可并行（1–2 人）；TASK-027 提前冻结 SSE 契约；每日站会跟踪关键路径；必要时 Lead 决定把 TASK-023/028 的非阻塞部分后移并登记 §13 | 第 3 周仍未完成 TASK-019/020 | 关键路径、TASK-015–028 |
| R-17 | 真实供应商联调依赖网络/额度/Key，阻塞 TASK-023/049/063 | 中 | 中 | 自动化一律用 `HttpServer` 桩；真实 Key 仅手工验证且验证后轮换；连通性验证可延后到 Sprint 4 之前完成 | 无法获取可用 Key/网络受限 | TASK-028/023/063 |
| R-18 | 并行撰写多份文档导致跨文档不一致（端口/错误码/IPC/表名/任务 ID） | 高 | 中 | 全部文档以基线为准；TASK-060 按基线 §15 全量核验；发现差异登记并推动修复；本文测试编号规则需与 TEST-PLAN.md 对齐（§4.3） | 审查发现同一事实多处不一致 | 基线 §15、TASK-060 |
| R-19 | 单点技能依赖（Electron/JNA/打包仅 1 人熟悉） | 中 | 高 | 关键任务结对（TASK-011/015/012 至少 2 人参与评审）；关键步骤写入 DEVELOPMENT/DEPLOYMENT；避免知识孤岛 | 关键人请假/阻塞导致任务停滞 | TASK-011/012/015 |
| R-20 | 范围蔓延（新增未映射能力/产品红线功能） | 中 | 高 | §2 映射表为范围守卫；§1.5 变更流程；PR 审查清单强制红线检查；红线相关需求立即 L4 升级 | 出现未映射 FR 的功能/隐藏类需求 | 基线 §0、§2.3、§11.3 |
| R-21 | Sprint 4 收口挤压（打包/文档/验收集中在最后 8.5 人日） | 中 | 高 | Sprint 3 末预留 2 人日集成缓冲（§3.4）；TASK-056 提前回归；文档在 Sprint 2/3 同步更新而非最后补写 | Sprint 4 第 1 天仍有 P0 缺陷 | §3.4、TASK-056/059 |
| R-22 | 测试覆盖率不达标或 E2E flaky 导致收口延期 | 中 | 中 | TASK-040 提前建立门禁；TASK-042 提前搭 E2E；TASK-059 收口前留出修复窗口；阈值以 TEST-PLAN.md 为准 | 覆盖率低于门槛、E2E 失败率 >0 | TASK-040/042/059 |

### 12.4 风险监控与升级

1. **复核节奏**：每日站会快速过 R-16/R-21/R-22（进度类）；每个 Sprint 评审核对全部风险状态并更新本表；发布前（TASK-064）做最终风险复核。
2. **升级条件**：风险概率/影响任一升为"高"且将在当前 Sprint 内发生 → 立即升级 Lead；涉及产品红线 → 立即 L4（§11.2）。
3. **闭环要求**：风险关闭需写明关闭依据（验证结果/证据）；转移为问题则登记对应任务与已知问题清单（TASK-064）。
4. **不虚构**：风险表中"未实测""未验证"项不得在对外文档中表述为已验证（R-13 等）。

---

## 13. 变更记录

> 本表记录 TASK-PLAN.md 自身的版本变更、任务字段/依赖/范围调整、以及影响任务计划的决策。按时间倒序或追加均可，但必须完整、可追溯；变更后需同步更新任务卡、§3 依赖图与 §10 状态表。

| 版本 | 日期 | 类型 | 变更内容 | 影响任务/章节 | 提出人 | 批准人 |
|---|---|---|---|---|---|---|
| v0.1 | 2026-11-30 | 初稿 | 首次成稿：任务管理规范（9 字段/状态流转/DoD）、18 项 FR 映射、里程碑与依赖图、关键路径、TASK-001–TASK-064 全量任务卡、状态总表、执行约定、风险登记表 | 全文 | 技术负责人 | 待评审 |

**后续变更填写模板**（追加行，不得删除历史行）：

| 版本 | 日期 | 类型（任务变更/依赖/范围/基线/文档） | 变更内容（含任务号与前后对比） | 影响任务/章节 | 提出人 | 批准人 |
|---|---|---|---|---|---|---|
| v0.1.x | YYYY-MM-DD | 任务变更 | TASK-0xx 的"验收标准"由 A 改为 B，原因：… | TASK-0xx、§10 | 责任人 | Lead |

---

## 14. 验收自检清单

> 本文档交付前由作者与审查人逐项核对；勾选表示已核验通过（本清单不表示任务已开发完成）。

**A. 范围与编号**

- [ ] TASK 编号连续覆盖 `TASK-001`–`TASK-064`，共 **64 条**，无缺号、无重复、无越界（001–064 之外不出现任务编号）。
- [ ] Sprint 划分与基线 §12 逐字一致：S0 = 001–014、S1 = 015–028、S2 = 029–042、S3 = 043–056、S4 = 057–064。
- [ ] Sprint 0 的 14 条任务名称、依赖、预估与基线 §12 表格逐条一致（TASK-001–TASK-014）。
- [ ] 每个任务都有 9 个固定字段（任务 ID、名称、需求描述、技术实现、前置依赖、修改文件、验收标准、测试用例、当前状态）。
- [x] 任务状态与 §10 汇总一致：截至 2026-12-01，`DONE` = 4（TASK-001～TASK-004）、`TODO` = 60；无虚构完成状态。

**B. 依赖与进度**

- [ ] 所有"前置依赖"只指向编号更小且真实存在的 TASK，无自依赖、无空号、无越界依赖。
- [ ] 依赖关系无环（按拓扑顺序检查通过）。
- [ ] 关键路径链路每一跳均为直接依赖，累计工时与 §3.4 一致（22 人日）。
- [ ] 里程碑 M0–M4 与 Sprint 出口标准一一对应，且可验证。
- [ ] 工时合计、缓冲（15%/20%）与相对周次自洽；未承诺未经验证的绝对日期。

**C. 范围映射**

- [ ] PRD 的 18 项 FR（FR-001–FR-018）均在 §2.1 映射到具体 TASK 与 Sprint，无遗漏。
- [ ] 每个 TASK 至少回指 1 项 FR/支撑能力；无"无需求来源"的任务。
- [ ] 用户场景 S1–S4 在 §2.2 有任务映射；V0.1 非目标（基线 §0）在 §2.3 明确排除，未排入任何任务。
- [ ] 覆盖能力：凭据管理（CredMan/DPAPI）、供应商/模型 CRUD、AI 三协议适配器、SSE 服务端、设置与提示词、问答 UI、Markdown/复制、历史会话、悬浮窗/快捷键/托盘、主题、打包安装、测试收口、文档更新、CHANGELOG、用户使用说明、V0.1 验收——逐项可在任务卡中找到对应任务。

**D. 任务卡质量**

- [ ] 每个任务"修改文件"给出具体仓库相对路径（如 `package.json`、`apps/server/pom.xml`、`apps/desktop/electron/main/index.ts`），非仅目录。
- [ ] 每个任务"验收标准"可勾选、可观察，无"能用/正常/良好"等模糊表述；至少 3 条。
- [ ] 每个任务"测试用例"至少 1 条编号用例（`UT-/IT-/E2E-`），并按 §4.2 模块码表登记。
- [ ] 测试用例编号在同一"类型+模块/流程"内唯一（脚本查重通过），与 TEST-PLAN.md 的对接约定（§4.3）明确。
- [ ] 需求描述/技术实现中的端口、路径、表名、错误码、IPC 通道、版本号与基线一致（抽查关键任务：007/011/015/020/027/049/058）。
- [ ] 涉及安全/Electron/打包的任务包含实机或静态检查证据要求，未虚构结果。

**E. 图表与结构**

- [ ] §3.2 mermaid 依赖图语法有效（渲染无错误），关键路径节点与正文一致。
- [ ] 文档头含版本/日期/状态/唯一事实来源/关联文档；目录与章节编号连续。
- [ ] §11 报告模板含"完成了什么/修改文件/功能/测试/结果/遗留/下一步"七项；阻塞升级为四级；审查清单覆盖功能/基线/安全/测试/质量/文档/提交。
- [ ] §12 风险登记表覆盖技术/环境/进度三类，引用 ADR 编号与实测环境事实（无 pnpm、无 VS Build Tools、未签名、jlink 风险、Win10 兼容）。
- [ ] §13 变更记录表存在且可追加；无删除历史行的行为。
- [ ] 文末"验收自检清单"存在（本清单），可逐项核对。

**F. 一致性（与基线 §15）**

- [ ] 端口 18765（回退 18766–18774）、`/api/v1`、`X-ICP-Token`、`ICP_*` 环境变量在全文一致。
- [ ] DB 文件名 `interview-copilot.db`、7 张表名/迁移文件名与基线一致。
- [ ] 错误码、SSE 事件名（start/delta/reasoning/usage/done/error）、IPC 通道名、路由、快捷键默认值、设置键名与基线一致。
- [ ] 版本矩阵（TS 5.9.3、Tailwind 3.4.19、ESLint 9.39.5、Boot 3.5.16、Flyway 11.7.2、MyBatis 3.0.5、JDK 21、Electron 45.5.0）未擅自更改。
- [ ] 产品红线（R-01–R-06）在本文被明确约束，任何任务均未描述禁止能力。

**G. 交付要求**

- [ ] 本文档为 `docs/TASK-PLAN.md` 单文件交付，未创建/修改其他仓库文件，未写代码/测试/构建产物。
- [ ] 行数 ≥750 行（实际行数见交付回复）。
- [ ] 中文表述，专业、可执行、无空话；mermaid 使用 ```mermaid 代码块。

---

**文档结束**。本文与 [`_design-baseline.md`](./_design-baseline.md) 冲突时以基线为准；任务状态以 §10 为唯一汇总，任务细节以任务卡为准。

---

# 附录 B：V0.2 Epic（基于简历与 JD 的 AI 智能面试系统）

> **V0.1 的 TASK-001～064 记录已冻结，本附录只追加 V0.2 内容，不修改上文任何状态与验收。**
> 依据：`docs/V0.2-ASSESSMENT.md`（决策 D1–D6 已批准）、ADR-021/022/023。
> 编号承接 V0.1，从 **TASK-065** 起。

## B.1 状态总表

| 任务 | 名称 | 阶段 | 状态 |
|---|---|---|---|
| TASK-065 | V3 数据模型迁移与证据索引（FTS5 探测+回退） | P1 | **DONE**（2026-12-04） |
| TASK-066 | 文档导入与解析（PDF/DOCX/TXT + 上传安全） | P1 | **DONE**（2026-12-04） |
| TASK-067 | 简历结构化解析（JSON schema + 置信度） | P1 | **DONE**（2026-12-04） |
| TASK-068 | 事实确认与来源管理（修正/删除即失效） | P1 | **DONE**（2026-12-04） |
| TASK-069 | 个人资料中心 UI | P1 | **DONE**（2026-12-04） |
| TASK-070 | 岗位档案与要求 CRUD（必备/加分分列） | P2 | **DONE**（2026-12-04） |
| TASK-071 | JD 智能解析 | P2 | **DONE**（2026-12-18） |
| TASK-072 | JD 管理 UI | P2 | **DONE**（2026-12-18） |
| TASK-073 | 匹配引擎（五状态 + 证据 + 缺口） | P3 | **DONE**（2026-12-19） |
| TASK-074 | 匹配结果持久化与 UI | P3 | **DONE**（2026-12-19） |
| TASK-075 | 面试重点生成 | P3 | **DONE**（2026-12-19） |
| TASK-076 | 证据检索（FTS5 + 过滤 + 预算裁剪） | P4 | **DONE**（2026-12-24） |
| TASK-077 | 三区 Prompt 组装与回答状态机 | P4 | **DONE**（2026-12-24） |
| TASK-078 | 事实核查器（语义支持校验 + 引用落库） | P4 | **DONE**（2026-12-24） |
| TASK-079 | 五种回答模式 | P4 | **DONE**（2026-12-24） |
| TASK-080 | 实时问答 UI（证据面板/缺口/发送范围） | P4 | **DONE**（2026-12-24） |
| TASK-081 | 会话与角色模型（V7：user_role/ai_persona/留存/语音开关） | P5 | **DONE**（2026-12-24） |
| TASK-082 | 面试计划生成与动态追问（AI 面试官） | P5 | **DONE**（2026-12-24） |
| TASK-083 | 双角色文本工作台 UI | P5 | **DONE**（2026-12-24） |
| TASK-084 | STT 供应商验证与配置（V8：stt_provider + interview_session.stt_provider_id + 凭据前缀） | P6 | **DONE（代码；2026-12-25）** — 真实供应商验证/费用/政策记录待补（D10 未核实） |
| TASK-085 | STT 适配器与转写接口（/voice/stt） | P6 | **DONE（代码；2026-12-25）** |
| TASK-086 | STT 语音输入工作台（录音/转写/编辑/确认提交） | P6 | **DONE（代码；2026-12-25）** |
| TASK-087 | 语音隐私与留存（音频零落盘 + 留存开关） | P6 | **DONE（代码；2026-12-25）** |
| TASK-088 | 双角色评价（证据化打分） | P7 | **DONE（代码；2026-12-25）** |
| TASK-089 | 训练报告与建议 | P7 | **DONE（代码；2026-12-25）** |
| TASK-090 | 历史训练记录与对比 | P7 | **DONE（代码；2026-12-25）** |
| TASK-091 | 端到端、安全、隐私与版本验收 | 收口 | **自动化收口 DONE（2026-12-25）；外部验收待执行**（真实 STT 供应商/数据政策 D10、真实麦克风手工验收、0.2.0 版本提升与发布） |

**统计**：DONE 27（代码/自动化收口）/ 发布前外部验收待执行 3 项（共 27）。



> 2026-12-26 第二轮整改（2026-12-26 下午）：AUD-04 主交付文档增量同步（新增 docs/V0.2-IMPLEMENTATION.md + 11 份文档顶部指引）；AUD-05 新增 FlywayMigrationTest.upgradesFromV010DatabasePreservingExistingData（V0.1.0→V10 迁移，保留旧数据/设置）；AUD-06 新增 ParentProcessWatchdog（ICP_PARENT_PID，强杀 Electron 后 Java 退出）+ E2E-PROC-001。verify 8/8（后端 730、前端 492、bundle 1905.2/1910）；全量 E2E 39 passed / 1 skipped（桌面空闲时）。

> 2026-12-26 发布前审查整改：AUD-01 发送竞态已修复并补单测/E2E；AUD-02 STT 供应商设置界面已补（SttProviderSettings.vue，4 单测）；E2E 用例加固并新增 E2E-SEND-001；bundle 总预算 1900→1910 KB（显式 +10KB）。仍待：AUD-04 文档同步、AUD-05 升级迁移测试、AUD-06 异常退出验证、AUD-09；以及 D10 真实 STT、真实麦克风与 0.2.0 构建。详见 docs/reports/ACCEPTANCE-0.2.0.md 第 7 节。更正：任务表实际为 TASK-065～091 共 27 项；此前沿用 R2 的“共 22 项”（070–091 口径）合计有误，现按表内实际行数口径统计。

> 迁移版本说明（2026-12-24）：TASK-071 新增 `V5__v02_jd_parse_prompt.sql`（`JD_PARSE`）；TASK-077 新增 `V6__v02_evidence_qa_prompt.sql`（`QA_EVIDENCE`）；TASK-081 新增 `V7__v02_interview_role_model.sql`（`interview_session` 加 `user_role`/`ai_persona`/`transcript_retention`/`voice_enabled`）。`stt_provider_id` 列由 TASK-084 的 V8 与 `stt_provider` 表一起新增（SQLite 不允许外键指向尚不存在的表，否则删除 `chat_session` 级联时会失败）；后续 V0.2 迁移版本号从 V8 起顺延。TASK-082 不新增迁移（计划由匹配 focus 确定性生成，进度从 `chat_message` 推导）；TASK-084 新增 `V8__v02_stt_provider_and_voice.sql`（`stt_provider`、`interview_session.stt_provider_id`、`voice_utterance`——后两者与 V8 表一起创建，`TASK-085` 直接使用 V8 结构）。

## B.2 TASK-065 完整任务卡（已完成）

- **任务 ID**：TASK-065
- **任务名称**：V3 数据模型迁移与证据索引
- **需求描述**：按 ADR-021 建立 V0.2 的 12 张表与 `chat_session` 三个可空列；证据索引采用"运行时探测 FTS5 + 回退普通索引表"，并在 `/health` 暴露 `features.fts5`。
- **技术实现**：
  - `V3__v02_profile_and_job.sql`：12 张表（含 `answer_evidence`、`interview_evaluation`）+ 索引 + `ALTER TABLE chat_session ADD COLUMN`（可空）；**不在迁移里建 FTS5 虚表**（避免打包环境不支持导致启动失败）。
  - `evidence/FtsSupport`：`detect()` 用 `temp.__fts5_probe` 探针；`ensureSchema(boolean)` 建虚表+三条同步触发器，或建 `project_fact_index` 回退表；`ensureSchema` 记录**实际选定**后端，保证 `tables()/summary()` 与建表一致。
  - `evidence/EvidenceIndexInitializer`：Flyway 之后执行；建表失败**自动降级**回退方案，不阻断启动。
  - `HealthController`：`data.features.fts5` 暴露能力，便于在任何环境确证。
- **验收标准（全部达成）**：
  - [x] 空库与 V0.1 既有库两路径均可迁移（打包环境实测 2→3 成功）
  - [x] FTS5 可用时建虚表+触发器；不可用时建回退表且**不抛错**
  - [x] 事实删除后索引行同步消失（触发器级验证）
  - [x] `chat_session` 新列可空且不破坏既有行
  - [x] `/health` 暴露 `features.fts5`
  - [x] **打包 Windows 环境实测 `fts5=true`**（非仅开发环境）
- **测试**：`FtsSupportTest`（5）、`V3MigrationAndIndexTest`（4）、`FlywayMigrationTest` 改为按迁移文件数动态断言（不再硬编码 2）
- **证据**：`TEST-REPORT-V0.1.md` 批次 62

## B.3 TASK-071 完整任务卡（已完成）

- **任务 ID**：TASK-071
- **任务名称**：JD 智能解析
- **需求描述**：解析 `job_profile.raw_text` 为必备/加分/经验/领域/软技能五类要求，并抽取年限、职级、领域；严格 JSON schema 校验；解析结果不得写入个人资料表。
- **技术实现**：
  - `V5__v02_jd_parse_prompt.sql`：新增内置 `JD_PARSE` 提示词模板（数据区隔离、五类定义、JSON 结构、长度限制）。
  - `JobParsePromptBuilder`：只读模板与 JD 原文，清洗伪造分隔标记；不读取简历内容。
  - `JobParsePayloadValidator`：严格校验类型/枚举/长度/数量，最多 100 条，按类别+技能去重。
  - `JobParseService`：复用 V0.1 AI 适配器收集流式文本 → JSON 校验 → 独立事务落库；失败置 `parse_status=FAILED` 且不写半成品要求；AI 调用期间不持有数据库连接（ADR-009）。
  - `JobParseWriterImpl`：只替换 `PENDING` 要求，保留用户已确认/已拒绝项；新要求默认 `PENDING`。
  - `JobController`：新增 `POST /jobs/{id}/parse`，同步返回解析后的岗位详情。
- **验收标准（全部达成）**：
  - [x] 6 组样例 JD（Java/前端/数据/Android/SRE/算法）的分类、年限、职级、领域落库（Mock 适配器锁定契约；真实供应商准确率需人工抽检）
  - [x] 非法枚举/超长/非法类型/非法 JSON 全部拒绝并置 `FAILED`，不写半成品
  - [x] 解析过程不写入 `user_profile`/`resume_*`/`project_*` 等个人资料表
  - [x] 重解析只替换待确认要求，已确认要求保留
  - [x] 提示词伪造标记注入被清洗；简历内容不进入 JD 解析 Prompt
- **测试**：`JobParsePayloadValidatorTest`（8）、`JobParsePromptBuilderTest`（3）、`JobParseServiceTest`（10）、`JobParseEndpointTest`（3）、`DefaultModelResolverTest`（6，解析默认模型选择链）；后端全量 575 passed；前端 454；`verify` 8/8。
- **证据**：`TEST-REPORT-V0.1.md` 批次 67。

## B.4 TASK-072 完整任务卡（已完成）

- **任务 ID**：TASK-072
- **任务名称**：JD 管理 UI
- **需求描述**：岗位列表 + JD 粘贴/上传 + AI 解析 + 必备/加分分列编辑与确认 + 多岗位切换；用户可纠正 AI 误判（如把「加分」改为「必备」并保存生效）。
- **技术实现**：
  - 后端：`JobImportService` 新增 `POST /jobs/import`，复用 TASK-066 的 `UploadGuard`（≤5 MB、扩展名+魔数）与 `DocumentTextExtractor`（PDF/DOCX/TXT 正文），只创建 `job_profile`（`parse_status=PENDING`），不写个人资料表。
  - 前端：`job-api.ts` 对齐 `/jobs` 信封契约；`JobsView.vue` 提供岗位列表、文件上传（`input type=file` + FormData，无新 IPC）、粘贴文本、保存并解析、五类要求分列（MUST/NICE 两主列 + EXPERIENCE/DOMAIN/SOFT 一行）、卡片内改类别/内容/程度后保存、确认/拒绝/删除、手动添加要求、岗位信息编辑、设为当前目标、删除岗位。
  - 路由/导航：新增 `/jobs`「岗位 JD」（侧边栏第 4 项）。
  - 默认模型选择：新增 `DefaultModelResolver`（简历/JD 解析共用）；当 `ai.defaultProviderId`/`ai.defaultModelKey` 均未设置时，回退到启用模型（优先 `is_default`），与问答页一致；不再要求用户手工写设置项。
- **验收标准（全部达成）**：
  - [x] E2E：粘贴 JD → 保存并解析 → 把「加分 Kafka」改为「必备」→ 保存生效（刷新后仍为 MUST）
  - [x] 上传 JD 文件（组件测试验证 FormData 上传；后端验证 TXT 导入、伪扩展名/超限拒绝）
  - [x] 类别修改在保存前即时移动到对应列，保存后才落库（避免误写）
  - [x] 多岗位切换、当前目标互斥、要求确认/拒绝/删除
  - [x] 解析失败显示可读错误且状态回到「解析失败」
- **测试**：`JobImportEndpointTest`（5）、`jobs-view.test.ts`（6）、`ui.test.ts` 路由断言、`DefaultModelResolverTest`（6）；`e2e/specs/jobs.spec.ts`（`E2E-JOB-001`，1 passed）；后端全量 575 passed；前端 454；`verify` 8/8。
- **证据**：`TEST-REPORT-V0.1.md` 批次 67。

## B.5 TASK-073 完整任务卡（已完成）

- **任务 ID**：TASK-073
- **任务名称**：匹配引擎（五状态 + 证据 + 缺口）
- **需求描述**：输入 `resumeId` + `jobId`，对每条岗位要求计算五状态、证据 `fact_id` 与缺口问题；不调用模型、不产生百分比、不写入个人资料表；TASK-073 只交付引擎与只读分析端点，TASK-074 已接入持久化与矩阵 UI（见 B.6）。
- **技术实现**：
  - `matching/MatchingEngine`：**确定性算法**（关键词 + 同义词 + 动作/场景判定），不调用 AI。
    - `MATCHED`：至少一条已确认（CONFIRMED）匹配事实带场景/动作，或属于职责/难点/方案/成果/指标类；
    - `PARTIALLY_MATCHED`：已确认事实只提到技能、缺少场景；
    - `NEEDS_CONFIRMATION`：仅存在待确认（PENDING）的匹配事实；
    - `USER_CONFIRMED_GAP`：无可用事实但存在被用户拒绝（REJECTED）的匹配事实（已拒绝事实不进 `fact_ids`）；
    - `NOT_EVIDENCED`：无任何匹配事实；`DELETED`、`AI_INFERRED`、`GENERAL_KNOWLEDGE` 不参与。
  - `matching/MatchingFactMapper`：只读查询事实信号（失败不写库）；`MatchingService`：校验简历/岗位存在，过滤 `REJECTED/DELETED` 要求，适配出入参并汇总状态计数；`MatchingController`：新增 `POST /matching/analyze`。
  - 证据强度：仅 `MATCHED`（1.0）/`PARTIALLY_MATCHED`（0.5）给出内部 `evidenceScore`；其余状态为 `null`（JSON 中省略），不输出百分比，界面不得以百分比展示。
  - 缺口文案不使用"不具备/不会"等能力断言，只描述"资料中未找到证据 / 缺少具体场景 / 待确认 / 已确认缺口"。
- **验收标准（全部达成）**：
  - [x] 五状态全部覆盖（单元测试 + 端点集成测试）；事实 `fact_id` 正确且去重排序
  - [x] `NOT_EVIDENCED` 文案不含"不具备"/"不会"；全量响应 JSON 亦断言不含"不具备"
  - [x] 空证据时 `evidenceScore` 为空；`DELETED` 事实、`AI_INFERRED`/`GENERAL_KNOWLEDGE` 事实不参与
  - [x] `REJECTED/DELETED` 要求被排除；`REJECTED` 事实只产生 `USER_CONFIRMED_GAP`，不作为证据
  - [x] 分析只读：不写 `profile_job_match`，不修改事实/要求/岗位（负向断言）
  - [x] 错误语义：缺参 400、简历不存在 404 `PROFILE_RESUME_NOT_FOUND`、岗位不存在 404 `JOB_NOT_FOUND`、无令牌 401
- **测试**：`MatchingEngineTest`（11，纯算法）、`MatchingEndpointTest`（4，端点 + 只读负向断言）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 68。

## B.6 TASK-074 完整任务卡（已完成）

- **任务 ID**：TASK-074
- **任务名称**：匹配结果持久化与矩阵 UI
- **需求描述**：将匹配结果写入 `profile_job_match`，提供读取最近结果的接口；增加 `/match` 页面展示五状态矩阵、证据与缺口，证据可点开看原文；编辑事实后重新匹配，结果与旧事实一致地更新。
- **技术实现**：
  - 后端持久化：`MatchingMatchMapper` + `MatchResultWriter`。每次 `POST /matching/analyze` 在单个短事务内按 `(resume_id, job_id)` **全量替换**：删除旧行后写入新行（`fact_ids` 为 JSON 数组，`evidence_score` 可为空，`gap_question` 可空），保证重算不残留旧证据/旧要求。
  - 读取接口：`GET /matching?resumeId&jobId` 读取最近已保存结果；没有结果时返回 `MATCH_NOT_READY`（404）。`MatchingMatchMapper.listByPair` 关联 `job_requirement`，排除后来被拒绝/删除的要求。
  - 错误码：新增 `MATCH_NOT_READY`（404，枚举 28 项；前后端共享文案表同步）。
  - 前端：`match-api.ts`；`MatchView.vue` + 路由 `/match` + 侧边栏「匹配分析」：简历/岗位选择、开始/重新匹配、状态计数、矩阵行（要求类别/技能/程度/状态/证据/缺口）、点击证据显示事实内容与原文出处；只展示状态与证据，不展示百分比/分数。
  - 证据跳原文：证据 chip → 页面内证据面板展示事实 `content`、`excerpt`（原文出处）、项目与确认状态。
- **验收标准（全部达成）**：
  - [x] `POST /matching/analyze` 持久化五状态；`GET /matching` 返回同一结果
  - [x] 证据可点开看到原文出处（组件测试 + E2E）
  - [x] 编辑事实后重新匹配：`Kafka` 从 `PARTIALLY_MATCHED` 变为 `MATCHED`，旧事实（DELETED）不再进入 `factIds`；结果行数不变（无重复）
  - [x] 重算一致性：同一 `(resumeId, jobId)` 全量替换，不残留旧行
  - [x] 未分析时 `GET /matching` 返回 404 `MATCH_NOT_READY`；缺参 400、资源不存在 404、无令牌 401
  - [x] 拒绝/删除的岗位要求不进入矩阵；前端不展示百分比/分数
- **测试**：`MatchingEndpointTest`（6）、`MatchingEngineTest`（11）、`match-view.test.ts`（3）、`ui.test.ts` 路由断言、`e2e/specs/match.spec.ts`；后端 592 passed、前端 457 passed、`verify` 8/8。
- **证据**：`TEST-REPORT-V0.1.md` 批次 69。

## B.7 TASK-075 完整任务卡（已完成）

- **任务 ID**：TASK-075
- **任务名称**：面试重点生成
- **需求描述**：从匹配结果推导面试准备重点与优先级；每项必须可追溯到 `job_requirement`；无 JD 时给出明确提示。确定性算法，不调用模型、不输出百分比。
- **技术实现**：
  - `matching/InterviewFocusService`：按「类别（MUST→NICE→EXPERIENCE→DOMAIN→SOFT）→ 状态（USER_CONFIRMED_GAP→NOT_EVIDENCED→NEEDS_CONFIRMATION→PARTIALLY_MATCHED→MATCHED）→ requirementId」排序，生成 `FocusItem`（`requirementId`、`category`、`skill`、`status`、`factIds`、`priority`、`priorityLevel`、`theme`、`reason`、`suggestedQuestion`）。
  - 优先级等级：MUST 恒为 HIGH；非 MUST 且非 MATCHED 为 MEDIUM；其余为 LOW。`priority` 为 1..N 的排序序号。
  - 缺口问题复用 `gapQuestion`；已匹配项生成深挖问题。文案不使用"不具备/不会"等能力断言。
  - `MatchingService` 在 `POST /matching/analyze` 与 `GET /matching` 的响应中追加 `focus` 与 `focusNotice`：无可用要求且无 JD 原文时提示先补充 JD；有 JD 但没有可用要求时提示先确认要求。无新增迁移。
  - 前端 `MatchView.vue` 增加「面试重点」区：优先级等级/序号、类别、技能、状态、原因、建议准备问题与「对应岗位要求 #id」；无 JD 时显示 `focusNotice`。
- **验收标准（全部达成）**：
  - [x] 每条面试重点都带 `requirementId`（来自 `job_requirement`）与 `factIds`；排序稳定且优先级可解释
  - [x] 无 JD / 无可用要求时返回明确可执行提示（端点测试覆盖两种文案）
  - [x] 重算后 `focus` 随事实/状态变化更新（E2E/端点测试）
  - [x] 不输出百分比/分数字段；文案无"不具备/不会"
  - [x] 前端「面试重点」区可见，且每项显示「对应岗位要求 #id」
- **测试**：`InterviewFocusServiceTest`（2）、`MatchingEndpointTest`（7）、`match-view.test.ts`（4）、`e2e/specs/match.spec.ts`；后端 595 passed、前端 458 passed、`verify` 8/8。
- **证据**：`TEST-REPORT-V0.1.md` 批次 70。

## B.8 TASK-076 完整任务卡（已完成）

- **任务 ID**：TASK-076
- **任务名称**：证据检索（FTS5 + 过滤 + 预算裁剪）
- **需求描述**：从结构化事实中检索与问题相关的证据集，供后续三区 Prompt/问答使用；必须支持 FTS5 与回退索引、结构化过滤、TopK 与预算裁剪、空证据降级，且不读取简历全文。
- **技术实现**：
  - `evidence/QueryKeywordExtractor`：小写/去问句套话、英文技术 token、中文 2/3 字 n-gram、同义词（Redis↔缓存等），关键词上限 40。
  - `evidence/EvidenceRetrievalService` + `EvidenceFact` / `JobRequirementEvidence` / `EvidenceCoverage` / `EvidenceSet`：
    - 简历只做 `COUNT(*)` 校验（不查 `content_text`）；岗位只查存在性与 `job_requirement`（排除 REJECTED/DELETED）。
    - 证据资格：`CONFIRMED`（非 `AI_INFERRED`/`GENERAL_KNOWLEDGE`）或 `PENDING + RESUME_EXTRACTED`；`REJECTED`/`DELETED` 永不返回。
    - FTS5 主召回；中文关键词/空结果/FTS 异常用 `project_fact` LIKE 兜底；FTS5 不可用走 `project_fact_index` 回退索引。
    - 去重、相关性排序、TopK（默认 8，可配）、预算裁剪（`context_window × 35%`；默认 context 8192；至少保留 3 条）。
    - 覆盖统计：`fts5`/`usedFts`/`topK`/`keywordCount`/`candidateCount`/`topKCandidateCount`/`returnedCount`/`droppedByTopK`/`droppedByBudget`/`budgetTokens`/`usedTokens`/`jobRequirementCount`/`hasEvidence`。
  - `evidence/FtsSupport`：回退表补上 insert/update/delete 三个同步触发器与启动补灌（修复 TASK-065 回退索引未维护的缺口）。
  - 本任务不新增 HTTP 端点（V0.2 API 表无 `/evidence`；由 TASK-077 在问答装配中使用）。
- **验收标准（全部达成）**：
  - [x] 只返回合法证据：另一份简历、REJECTED、DELETED、AI_INFERRED、GENERAL_KNOWLEDGE、PENDING USER_ADDED 均被排除
  - [x] 空问题/无关键词/无事实/无关问题返回空证据且不抛错；证明不降级读取简历全文
  - [x] TopK 生效（6 条取 4）；预算极小（context_window=10）仍保留 3 条并标注 droppedByBudget
  - [x] 事实删除/修正后立即不再命中；新事实可被检索
  - [x] FTS5 不可用时通过回退索引检索成功（含触发器与补灌）；删除后回退索引同步移除
  - [x] 1k 事实检索平均 < 50ms（预热后 5 次平均）
  - [x] SQL 不查询 `resume_document.content_text`（用 RecordingJdbcTemplate 直接断言）
- **测试**：`EvidenceRetrievalServiceTest`（9）、`FtsSupportTest`（5）；后端 604 passed、前端 458 passed、`verify` 8/8。
- **证据**：`TEST-REPORT-V0.1.md` 批次 71。

## B.9 TASK-077 完整任务卡（已完成）

- **任务 ID**：TASK-077
- **任务名称**：三区 Prompt 组装与回答状态机
- **需求描述**：把 `EvidenceSet` 装配为「区1 用户事实 / 区2 岗位要求 / 区3 通用知识」三区物理隔离的提示词，并定义回答状态机四态（`SUPPORTED` / `PARTIALLY_SUPPORTED` / `UNSUPPORTED` / `GENERAL_KNOWLEDGE`）。
- **技术实现**：
  - `V6__v02_evidence_qa_prompt.sql`：新增内置 `QA_EVIDENCE` 模板；变量 `question`/`answer_mode`/`user_facts`/`job_requirements`/`evidence_coverage`；固定三区顺序与边界标记，要求输出结构化 JSON（`answerMarkdown`/`usedFactIds`/`claims`/`gaps`/`followUps`）。
  - `evidence/EvidencePromptAssembler`：只把 `EvidenceSet.facts` 填区1（带 fact_id、category、source、status、原文）、`jobRequirements` 填区2（带 requirement_id、MUST/NICE 等类别）、区3 为固定通用知识规则；覆盖信息来自 `EvidenceCoverage`；动态数据清洗分区标记与区标题，单次变量替换防递归注入；空证据给出明确降级文本；返回与 V0.1 兼容的 `AssembledPrompt`。
  - `evidence/AnswerStateMachine` + `AnswerStatus` / `ClaimKind` / `ClaimSupport` / `ClaimVerdict`：消费逐条 claim 核验结果；任一 PROJECT claim 为 UNSUPPORTED → UNSUPPORTED；无 PROJECT claim → GENERAL_KNOWLEDGE；存在 PARTIAL/未知支持度 → PARTIALLY_SUPPORTED；全部 SUPPORTED → SUPPORTED。
  - 本任务不新增 HTTP 端点，也不改 `/chat/completions` 默认行为；由 TASK-078 的事实核查器接入并落库/输出状态。
- **验收标准（全部达成）**：
  - [x] 三区按固定顺序渲染；模板变量全部替换；快照断言区1/区2/区3 不混排
  - [x] 区1 不出现岗位要求编号/区2 内容；区2 不出现 fact_id；区3 不注入任何事实内容
  - [x] 动态数据中的分区标记/区标题被清洗，模板边界各只出现一次
  - [x] 空证据仍输出显式降级文本（无事实、无岗位要求、无覆盖信息）
  - [x] 回答状态四值全覆盖；未知/缺失支持度不当作 SUPPORTED；无 PROJECT claim 归为 GENERAL_KNOWLEDGE
- **测试**：`EvidencePromptAssemblerTest`（4）、`AnswerStateMachineTest`（6）、prompt 数量/迁移契约测试同步；后端 614 passed、前端 458 passed、`verify` 8/8。
- **证据**：`TEST-REPORT-V0.1.md` 批次 72。

## B.10 TASK-078 完整任务卡（已完成）

- **任务 ID**：TASK-078
- **任务名称**：事实核查器（语义支持校验 + 引用落库）
- **需求描述**：解析模型结构化回答，按 ADR-022 C1–C5 做确定性语义支持校验；无依据的个人经历剥离并从回答中删除；数字必须有据；结果写入 `answer_evidence`，并给出回答状态/缺口。
- **技术实现**：
  - `evidence/AnswerPayloadParser`：解析 `answerMarkdown`/`usedFactIds`/`claims`/`gaps`/`followUps`；容忍 json 围栏与前后解说；非法 kind/类型/JSON 抛出可读异常。
  - `evidence/AnswerVerifier`：纯 Java 确定性核查（不二次调模型）。
    - C1：factId 缺失或不存在 → UNSUPPORTED + 剥离；
    - C2：其他简历、REJECTED/DELETED、AI_INFERRED/GENERAL_KNOWLEDGE → UNSUPPORTED + 剥离；
    - C3：技术实体（英文 token + 中文技术词 + 同义词）、动作强度分级（了解<使用<负责<主导）、业务场景对象、泛化表述；核心要素缺失 → UNSUPPORTED，部分缺失或动作强度不足 → PARTIAL；
    - C4：claim 数字在证据中无对应值 → PARTIAL，写 gap「资料中无此数据」；不删句；
    - C5：敏感个人经历缺少 CONFIRMED 证据 → PARTIAL；非敏感未确认证据也降级；
    - 无证据的泛泛陈述（无法对齐技术/场景）→ UNSUPPORTED；通用知识 claim → GENERAL，不允许借用 factId。
  - `evidence/AnswerFactMapper`：按 factId 只读 `content/tech_terms/source_type/confirm_status/resume_id`，不读简历全文。
  - `evidence/AnswerEvidenceMapper` + `AnswerEvidenceWriter`：按 assistant 消息短事务全量替换 `answer_evidence`；`UNSUPPORTED` 记录的 `fact_id` 置空（避免跨简历/失效引用）；支持重复核查幂等。
  - `evidence/AnswerVerificationService`：`verifyRaw` / `verify`（不落库）与 `verifyAndPersist`（校验消息存在、解析、核验、落库）；不修改事实/简历。
  - 本任务不新增 HTTP 端点、不改 V0.1 默认问答行为；由 TASK-080 的实时问答接入并展示状态/证据。
- **验收标准（全部达成）**：
  - [x] 编造（缺 factId/未知/其他简历/已拒绝/已删除/推断来源）被剥离且状态降级为 UNSUPPORTED
  - [x] 数字必须有据：无对应数值 → PARTIAL + `资料中无此数据`；有证据时 SUPPORTED
  - [x] C3 语义支持：技术实体不匹配/动作强度不足/泛化表述不能 SUPPORTED；不能对齐任何技术或场景的陈述被剥离
  - [x] C5：未确认/待确认证据不能支撑敏感个人经历；通用知识单独归为 GENERAL_KNOWLEDGE
  - [x] 引用落库：`answer_evidence` 写入每条 claim 的 support_level、fact_id、reason、claim_excerpt；重复核查不重复
  - [x] 场景 3：已确认 Redis 但无性能数据 → SUPPORTED 且 gaps 含「缺量化指标」
  - [x] 已删除事实重新核查后旧引用消失，旧 `answer_evidence` 行被替换
- **测试**：`AnswerVerifierTest`（14）、`AnswerPayloadParserTest`（3）、`AnswerVerificationServiceTest`（6）；后端 637 passed、前端 458 passed、`verify` 8/8。
- **证据**：`TEST-REPORT-V0.1.md` 批次 73。

## B.11 TASK-079 完整任务卡（已完成）

- **任务 ID**：TASK-079
- **任务名称**：五种回答模式
- **需求描述**：支持 `CONCISE` / `STANDARD` / `DEEP` / `STAR` / `PRINCIPLE` 五种回答模式；模式只影响结构与长度，不得覆盖三区隔离/证据引用/防编造；原理模式禁止第一人称个人经历陈述。
- **技术实现**：
  - `evidence/AnswerMode`：五模式枚举、标签、模式约束文案；`allowsPersonalExperience()` 仅 PRINCIPLE 为 false；`parse` 严格解析（非法抛错、空默认 STANDARD），`fromOrDefault` 宽松回退。
  - `EvidencePromptAssembler`：`{{answer_mode}}` 渲染为 `MODE（标签）` + 该模式约束说明；未知模式回退 STANDARD；已有三区隔离/防编造规则仍位于模式约束之后并声明优先。
  - `AnswerVerifier`：新增带模式的重载；PRINCIPLE 模式下任何 PROJECT claim 一律判 UNSUPPORTED、从 `answerMarkdown` 剥离并记录原因「PRINCIPLE 模式禁止个人经历陈述」；GENERAL claim 保留。
  - `AnswerVerificationService`：新增带 `AnswerMode` 的 `verifyRaw`/`verify`/`verifyAndPersist` 重载；旧签名默认 STANDARD，保持 V0.1/前序任务兼容。
- **验收标准（全部达成）**：
  - [x] 五模式枚举齐全，每个模式有非空标签与结构约束说明
  - [x] 每种模式进入 Prompt 时都有独立约束；未知模式回退 STANDARD，不会把未知值直接注入
  - [x] PRINCIPLE 模式：PROJECT claim 被剥离、`usedFactIds` 为空、状态 `UNSUPPORTED`；仅 GENERAL 时仍为 `GENERAL_KNOWLEDGE`
  - [x] PRINCIPLE 模式落库时 `answer_evidence` 记录为 UNSUPPORTED 且 `fact_id=null`，GENERAL 记录保留
  - [x] 非 PRINCIPLE 模式行为与原 STANDARD 路径一致（既有 78/77 测试全部通过）
- **测试**：`AnswerModeTest`（4）、`EvidencePromptAssemblerTest`（6）、`AnswerVerifierTest`（16）、`AnswerVerificationServiceTest`（7）；后端 646 passed、前端 458 passed、`verify` 8/8。
- **证据**：`TEST-REPORT-V0.1.md` 批次 74。

## B.12 TASK-080 完整任务卡（已完成）

- **任务 ID**：TASK-080
- **任务名称**：实时问答 UI（证据面板/缺口/发送范围）
- **需求描述**：在 `/chat/completions` 上以可选字段接入证据化问答（`resumeId`、`jobId`、`answerMode`），未提供时保持 V0.1 行为；前端提供简历/岗位/回答模式选择，回答展示状态徽标、证据（含原文/确认状态/是否引用）、缺口、追问与「本次发送内容」查看（D6）。
- **技术实现**：
  - 后端 `ChatCompletionRequest` 新增可选 `resumeId`/`jobId`/`answerMode`；`preflight` 校验：`jobId` 必须配 `resumeId`、ID 为正、模式合法、简历/岗位存在（错误在 SSE 开始前返回标准 JSON 错误体）。
  - `EvidenceRetrievalService.validateTargets`：只做存在性校验（供 preflight，避免流开始后才 404）。
  - `ChatService`：提供 `resumeId` 时走证据化路径——`EvidenceRetrievalService.retrieve` → `EvidencePromptAssembler` 三区 Prompt → 缓冲模型 JSON 输出 → `AnswerVerificationService.verifyAndPersist` → 以 `delta` 分块发送核查后的 `answerMarkdown`；`start` 事件附 `answerMode` 与 `sendScope`；`done` 事件附 `answerStatus`/`degraded`/`usedFactIds`/`gaps`/`followUps`/`claims`/`evidence`。
  - 结构化解析或核查异常 → 按 ADR-022 降级为纯文本：追加降级提示、`answerStatus=UNSUPPORTED`、`degraded=true`、不写 `answer_evidence`；绝不把未校验内容标记为 SUPPORTED。
  - `stream=false` 同步路径同样支持证据化（返回核查后的 Markdown 并落引用）；中途取消不强制解析（原样保留，不写引用）。
  - 未提供 `resumeId` 时：忽略 `answerMode`、不检索、不注入三区、不改变任何 V0.1 事件/数据库行为。
  - 前端 `useSseChat`：`SendOptions` 增加可选 `resumeId`/`jobId`/`answerMode`，**只有显式选择简历才发送**；`onStart` 保存 `sendScope`/`answerMode`，`onDone` 保存状态/证据/缺口/追问/claims。
  - 前端 `services/answer-mode.ts`（模式/状态展示元数据）、`components/chat/AnswerEvidence.vue`（纯文本渲染证据面板、逐条核查、「本次发送内容」可折叠查看）、`MessageItem.vue` 接入；`ChatView.vue` 增加简历/岗位/回答模式选择区，未选简历时禁用岗位/模式并保持 V0.1。
  - 共享 `SseStartPayload`/`SseDonePayload` 增加可选字段（向后兼容）；E2E 桩 `stub-ai.ts` 识别三区 Prompt，读取证据中的 `fact_id` 返回 ADR-022 结构化 JSON。
- **验收标准（全部达成）**：
  - [x] E2E：未选简历时问答保持 V0.1（无证据面板）；选简历/岗位后提问看到状态徽标、证据（已引用/原文）、缺口与追问
  - [x] 「本次发送内容」可查看：回答模式、个人事实/岗位要求清单、覆盖信息、通用知识指令；不显示/不发送简历全文
  - [x] 证据化回答以核查后的 `answerMarkdown` 输出（客户端不见原始 JSON）；`answerStatus`/`usedFactIds`/`gaps` 等来自服务端确定性结果
  - [x] PRINCIPLE 模式经 `/chat/completions` 生效：个人经历陈述被剥离，状态 UNSUPPORTED
  - [x] 解析失败降级：`degraded=true`、状态 UNSUPPORTED、无 `answer_evidence` 写入
  - [x] 非法模式 / jobId 无 resumeId / 简历或岗位不存在 → SSE 开始前返回 400/404；不产生消息
  - [x] `POST /chat/completions` 无 `resumeId` 时请求/响应/落库与 V0.1 一致（既有 56 个 chat 测试全绿）
  - [x] `answer_evidence` 按 assistant 消息写入；助手消息内容为核查后 Markdown
- **测试**：`EvidenceChatEndpointTest`（6）、`answer-evidence.test.ts`（6）、`use-sse-chat.test.ts`（+2）、`views.test.ts`（+1）、`e2e/specs/evidence-chat.spec.ts`（1）；后端 652 passed、前端 467 passed、`typecheck` 通过、`verify` 8/8、E2E 证据化问答 1 passed。
- **跟进项**：历史会话重载时未重建证据面板/发送范围（`answer_evidence` 已落库，可在后续扩展 messages 响应或单独查询）；证据化模式下的多轮历史暂不注入三区 Prompt（当前以本轮问题与证据集为准）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 75。

## B.13 TASK-081 完整任务卡（已完成）

- **任务 ID**：TASK-081
- **任务名称**：会话与角色模型（V7：user_role/ai_persona/留存/语音开关）
- **需求描述**：在 `interview_session` 上建立双角色会话模型（用户是候选人 / 用户是面试官；AI 只扮演用户本人），记录留存策略与语音开关，提供创建与结束接口；一场面试 = 1 条 `chat_session` + 1 条 `interview_session`（1:1），角色标签必须由 `user_role` 反推，结束/删除按留存策略清理。
- **技术实现**：
  - `V7__v02_interview_role_model.sql`：`interview_session` 追加 4 列——`user_role`（CANDIDATE/INTERVIEWER，CHECK）、`ai_persona`（仅 SELF，CHECK 拒绝 IDEAL）、`transcript_retention`（DISCARD 默认 / SAVE）、`voice_enabled`（0/1 默认 0）。`stt_provider_id` 移至 V8（TASK-084）与 `stt_provider` 表一起创建。
  - 枚举：`UserRole`（含四组合标签映射 `labelFor(chatRole)`，未知 role 抛错）、`AiPersona`（仅 SELF，拒绝 IDEAL）、`TranscriptRetention`（默认 DISCARD）、`InterviewMode`（默认 MOCK_INTERVIEW；chat scene 映射）、`InterviewDifficulty`。
  - `InterviewSession` 实体 + `InterviewSessionMapper`（insert/findById/findBySessionId/finishActive；`WHERE status='ACTIVE'` 防并发重复结束）。
  - `InterviewSessionService`：
    - 创建（单事务）：校验角色/扮演对象/留存/模式/难度/转数/answerMode；校验简历/岗位存在；`SessionService.create` 建 `chat_session`（MOCK_INTERVIEW → scene=MOCK_INTERVIEW；CANDIDATE 默认 `MOCK_INTERVIEWER`，其余 `QA_DEFAULT`），再写 `interview_session`（1:1 唯一）。
    - `sttProviderId` 非空当前返回 400「尚未开放」（`stt_provider` 表在 V8 才存在，避免 500）。
    - 结束：非 ACTIVE → 409 `INTERVIEW_SESSION_CLOSED`；SAVE → 置 FINISHED + ended_at，保留消息；DISCARD → 置 FINISHED 后物理删除 `chat_session`（级联删除消息/引用/`interview_session` 行），DB 无残留。
    - 响应 `InterviewSessionResponse` 携带 `roleLabels{user, assistant}`（由 userRole 反推）；`InterviewFinishResponse` 说明留存策略与实际是否删除。
  - `InterviewController`：`POST /interview/sessions`、`POST /interview/sessions/{id}/finish`（本任务不含 `/next`、`/answers`、`/report`）。
  - 错误码新增 `INTERVIEW_SESSION_CLOSED`（409，枚举 29 项；前后端共享 `ERROR_CODES`/文案表同步）。
- **验收标准（全部达成）**：
  - [x] 创建即 1:1 绑定（`chat_session` + `interview_session`）；同一 `session_id` 重复插入被唯一约束拒绝
  - [x] 角色映射四组合正确：CANDIDATE user=我（候选人）/ assistant=AI 面试官；INTERVIEWER user=我（面试官）/ assistant=AI（模拟我）；未知 role 不猜、直接报错
  - [x] `ai_persona` 仅 SELF；`IDEAL` 在 API（400）与数据库 CHECK 两层都被拒绝
  - [x] 两角色各一轮文本消息可写入（role 仍为 user/assistant，标签由 user_role 反推）
  - [x] 留存落库：默认 DISCARD / 可选 SAVE；voiceEnabled 默认 false，可存 true；answerMode/difficulty/plannedTurns/resume/job 落库
  - [x] 结束 SAVE：保留会话与消息，状态 FINISHED + ended_at；重复结束 409 `INTERVIEW_SESSION_CLOSED`
  - [x] 结束 DISCARD：`chat_session`/`chat_message`/`interview_session` 均无残留；再次结束 404
  - [x] 删除级联：删除 `chat_session` 级联删除 `interview_session` 与消息；删除简历/岗位将面试记录外键置 NULL
  - [x] 非法参数（角色/模式/留存/难度/plannedTurns/sttProviderId/不存在简历或岗位）均被拒绝且不产生会话
- **测试**：`InterviewRoleMappingTest`（7）、`InterviewSessionMigrationTest`（4）、`InterviewSessionEndpointTest`（8）；后端 671 passed、前端 467 passed、`typecheck` 通过、`verify` 8/8。
- **设计决策/偏差记录**：D-152（`stt_provider_id` 从 V7 移到 V8：SQLite 不允许外键指向不存在的表，否则删除 `chat_session` 级联时报 `no such table: main.stt_provider`）；`sttProviderId` 在 TASK-084 之前保持拒绝。
- **证据**：`TEST-REPORT-V0.1.md` 批次 76。

## B.14 TASK-082 完整任务卡（已完成）

- **任务 ID**：TASK-082
- **任务名称**：面试计划生成与动态追问（AI 面试官）
- **需求描述**：为候选人角色（`user_role=CANDIDATE`）生成按 JD + 简历的面试计划，并按回答动态决定追问/纠偏/推进；追问同一主题 ≤3 次、不重复同题、计划耗尽返回结束；支持退出后恢复。
- **技术实现**：
  - `matching/MatchingService.preview`：只计算匹配分析不持久化（复用面试重点 focus），避免“生成计划”产生 `profile_job_match` 副作用。
  - `interview/InterviewPlanService`：确定性生成计划。
    - 简历 + 岗位：按 `InterviewFocusService` 优先级（MUST→NICE→EXPERIENCE→DOMAIN→SOFT，缺口优先）取前 `plannedTurns`（默认 5）题，不机械“每类各一题”，MUST 优先覆盖；题目去重。
    - 仅岗位：按岗位要求生成问题（不引用个人经历证据）。
    - 仅简历：按可引用事实（`CONFIRMED` 或 `PENDING + RESUME_EXTRACTED`）生成问题。
    - 无上下文：通用面试问题。
  - `interview/InterviewAnswerAnalyzer`：确定性四维判定（正确性/深度/真实性/取舍），输出 `CLEAR / VAGUE / WRONG`：
    - 否认已确认事实中的主题/技术（“我没用过 Redis”）→ `WRONG`（纠偏，引用已确认事实内容，不改事实）；
    - 回答过短（去空白 <20 字）、含含糊表述、无可核对细节 → `VAGUE`（追问）；
    - 其余 → `CLEAR`；`PENDING/AI_INFERRED` 事实不构成“矛盾”；不输出百分比/总分。
  - `interview/InterviewDialogService`：
    - 状态不落额外表：计划可复现，进度从已完成 `chat_message` 推导（主问题文本匹配计划，其余 assistant 消息计为追问）；重启/退出后可恢复。
    - `POST /interview/sessions/{id}/next`：返回当前未回答问题（幂等）；否则按判定生成追问/纠偏（同一主问题 ≤3 次）或推进下一主问题/`FINISHED`；问题写入 assistant 消息；响应含 `kind`、`turnNo`、`followUpNo`、`followUpLimit=3`、`topic`、`plan`（含 `asked`）、`analysis`、`notice`。
    - `POST /interview/sessions/{id}/answers`：写入 user 回答并返回四维判定与 `followUpExpected`（不直接写追问）。
    - 仅 `CANDIDATE` 角色可用（`INTERVIEWER` 返回 400）；已结束返回 409 `INTERVIEW_SESSION_CLOSED`；无待回答问题 400；问题文本去重（必要时附题号区分）。
  - `InterviewController` 增加 `/sessions/{id}/next`、`/sessions/{id}/answers`；新增 DTO（`InterviewAnswerRequest`、`InterviewAnswerResponse`、`InterviewNextResponse`、`InterviewPlanView`、`InterviewPlanItemView`、`AnswerAnalysis`）。
- **验收标准（全部达成）**：
  - [x] 计划覆盖 JD 必备项：MUST 优先于 NICE/DOMAIN；`plannedTurns=2` 且 2 个 MUST 时两题均为 MUST（不是每类各一题）
  - [x] 题数可配（`plannedTurns`；可用主题不足时按实际数量并给出 notice）
  - [x] 含糊 → 追问；同一主问题最多 3 次追问，第 3 次追问后回答仍含糊则推进下一主问题；新主问题追问计数重置
  - [x] 错误 → 纠偏：否认已确认事实时 `WRONG`，纠正话术引用已确认事实内容（`referencedFactIds` 可追溯）
  - [x] 清晰回答直接推进下一题；未回答时重复 `/next` 幂等不重复写入
  - [x] 不重复同题：所有主问题/追问文本去重（测试断言集合 size）
  - [x] 计划耗尽返回 `FINISHED`（不写新消息），随后 `/finish` 正常结束
  - [x] 降级计划：仅岗位/仅简历/无上下文/岗位无要求均可生成可用计划并给出明确 notice
  - [x] 计划生成不持久化匹配结果（`profile_job_match` 计数为 0）
  - [x] 退出可恢复：进度仅依赖消息；未找到内存状态也可继续（新增调用直接推导）
- **测试**：`InterviewAnswerAnalyzerTest`（7）、`InterviewDialogEndpointTest`（6）；后端 684 passed、前端 467 passed、`typecheck` 通过、`verify` 8/8。
- **设计决策**：D-154（TASK-082 的判定与追问/纠偏话术采用确定性引擎，不调用模型；优先保证“追问 ≤3 / 不重复 / 矛盾纠偏”可验证且不编造；自然语言润色可在后续以不改变判定结果的方式叠加）；D-155（不新增计划/轮次表：计划由匹配 focus 确定性生成、进度从消息推导，符合“只增表”且避免额外迁移）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 77。

## B.15 TASK-083 完整任务卡（已完成）

- **任务 ID**：TASK-083
- **任务名称**：双角色文本工作台 UI
- **需求描述**：在 `/interview` 提供双角色文本工作台：候选人由 AI 面试官按计划提问/追问/纠偏并作答、查看计划预览、结束；面试官提问、AI 只扮演用户本人回答；角色标签由 `user_role` 反推；结束按留存策略清理或保留；支持中途退出后恢复。
- **技术实现**：
  - 后端补充 `GET /interview/sessions/{id}`（会话详情/恢复用，含角色标签、留存策略、上下文绑定），不新增迁移。
  - 前端 `services/interview-api.ts`：创建/详情/`/next`/`/answers`/`/finish`/消息读取；模式/留存/判定/四维标签常量。
  - `views/InterviewView.vue`：
    - 创建表单：角色（CANDIDATE/INTERVIEWER）、可选简历/岗位、计划题数（候选人）、留存策略（DISCARD 默认/SAVE）；角色说明与留存后果提示；不提供语音（TASK-086）。
    - 候选人：创建后调用 `/next` 展示计划预览（题号/类别/技能/状态/已问标记）与首题；回答 → 展示四维判定（判定/原因/正确性/深度/真实性/取舍）→ 继续获取追问/纠偏/下一题；计划耗尽显示完成提示；结束调用 `/finish`。
    - 面试官：复用 `useSseChat` + `/chat/completions`，发送时携带 `sessionId`/`resumeId`/`jobId`/`answerMode`（有简历走证据化链路），复用 `ModelSelector`；AI 只扮演本人（`aiPersona=SELF`）。
    - 角色标签：所有消息使用后端返回的 `roleLabels`（我（候选人）/AI 面试官；我（面试官）/AI（模拟我）），不按消息内容猜身份。
    - 留存：DISCARD 结束清空消息/计划并提示“已删除”；SAVE 结束保留当前展示并提示“已保存”。
    - 恢复：本地存储仅保存 `{interviewId, chatSessionId, userRole}`（不含转写内容）；重新进入时 `GET /interview/sessions/{id}` + 角色对应恢复（候选人 `/next`、面试官读历史消息）；失效/非 ACTIVE 指针自动清理。
  - `components/interview/InterviewTranscript.vue`：按 `roleLabels` 渲染气泡、流式占位与证据状态标签；纯文本渲染（插值）。
  - 路由与导航：`/interview`，侧栏「模拟面试」。
  - 测试：`interview-view.test.ts`（4）、`e2e/specs/interview.spec.ts`（2）、`ui.test.ts` 路由断言增加 `/interview`；后端 `InterviewSessionEndpointTest` 增加 GET 详情用例。
- **验收标准（全部达成）**：
  - [x] 两角色标签正确：`roleLabels` 四组合由后端给出，UI 显示为候选人与面试官两套标签（E2E 断言首/末气泡 `data-role-label`）
  - [x] 关闭留存结束即清理：DISCARD 结束响应 `transcriptDeleted=true`，UI 清空消息/计划/指针；E2E 直接查询 `chat/sessions/{id}/messages` 与 `interview/sessions/{id}` 均为 404
  - [x] SAVE 结束保留：结束响应 `transcriptDeleted=false`；UI 保留消息；E2E 查询消息仍为 200 且含两条消息，详情状态 FINISHED
  - [x] 计划预览/逐题作答/追问/结束：计划 2 题、含糊→追问、清晰→推进第二题、计划完成提示、结束按钮
  - [x] 中途退出可恢复：切到「历史」再回「模拟面试」后计划/首题恢复；本地仅保存定位信息
  - [x] 面试官 AI 只扮演本人：发送请求携带 `resumeId`/`jobId`/`answerMode`，证据化回答经核查后展示，标签为「AI（模拟我）」
  - [x] 失效指针（会话已结束/删除）清理并回到创建表单
- **测试**：`interview-view.test.ts`（4）、`interview.spec.ts`（2）、`InterviewSessionEndpointTest`（9）；后端 685 passed、前端 471 passed、`typecheck` 通过、`verify` 8/8、E2E 模拟面试 2 passed。
- **设计决策**：D-156（恢复仅用本地 `interviewId` 指针 + `GET /interview/sessions/{id}`，不把转写内容写入 localStorage；`interview_session` 不新增列/表）；D-157（工作台对话展示使用纯文本而非 Markdown，避免引入新渲染依赖；后续可复用 Markdown 渲染）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 78。

## B.16 TASK-084 完整任务卡（代码已完成；真实供应商验证待补）

- **任务 ID**：TASK-084
- **任务名称**：STT 供应商验证与配置（V8：stt_provider + interview_session.stt_provider_id + 凭据前缀）
- **需求描述**：新增与 LLM 供应商隔离的 STT 供应商配置（CRUD + 连通性测试 + 凭据前缀 `InterviewCopilot:stt-provider:<code>`），记录真实供应商接口/费用/延迟/数据政策；无 Key 明确报错；不实现 TTS/本地模型/隐藏录音。
- **技术实现**：
  - `V8__v02_stt_provider_and_voice.sql`：`stt_provider`（code/name/protocol/base_url/language/enabled/is_builtin/sort_order/credential_ref/key_hint/created_at/updated_at；protocol CHECK 仅 `OPENAI_STT`）；`interview_session.stt_provider_id` 可空外键（TASK-081 拆分至此）；`voice_utterance`（session_id/speaker/started_at/text/duration_ms/edited/created_at，**不含音频列**，随 `chat_session` 级联删除）。
  - 凭据前缀隔离：`MaskUtil.STT_TARGET_PREFIX`、`sttTargetFor(code)`；`DpapiFallback` 支持两种 target（STT 文件放 `secrets/stt/` 子目录，避免 code 重名覆盖）；`CredentialService` 新增 `saveStt/loadStt/existsStt/deleteStt`，`FallbackCredentialService`/`WindowsCredentialManager`/测试桩实现 target 级操作。
  - 孤儿清理不变：仍只枚举 `InterviewCopilot:ai-provider:*`，不会枚举/删除 STT 凭据；删除 STT 只删 stt 前缀。
  - `stt/SttProviderService`：列表/详情/创建/部分更新/删除；code 只允许 `[a-z0-9-]`（≤64）；重复 code 409；协议仅 `OPENAI_STT`；baseUrl 必须 http/https，远程必须 HTTPS（本地回环允许 http 供开发/测试）；apiKey 仅进凭据库（不落 DB、不回显、不回传 credentialRef）；响应只给 `hasCredential`/`keyHint`（末 4 位）；创建写库失败补偿删除凭据；更新空 apiKey 不覆盖；删除先凭据后 DB。
  - `SttProviderProbeService`：`POST /stt/providers/{id}/test` 只做 `GET {baseUrl}/models`（Bearer Key，超时 15s 默认，可配 `app.stt.probe-timeout-ms`）→ 校验可达与鉴权；**不上传音频、不产生转写费用**；无 Key 409 `CONFIG_KEY_UNAVAILABLE`；401/403 → 502 `AI_PROVIDER_AUTH_FAILED`；超时 504；连接失败 502；其他状态 `AI_PROVIDER_BAD_RESPONSE`；响应体与错误中不含 Key。
  - `SttProviderController`：`GET/POST /stt/providers`、`GET/PUT/DELETE /stt/providers/{id}`、`POST /stt/providers/{id}/test`。
  - `InterviewSessionService`：允许创建时传入已存在的 `sttProviderId`（不存在 → 404「STT 供应商不存在」），创建响应/详情带 `sttProviderId`；删除 STT 供应商 → `interview_session.stt_provider_id` 置 NULL（面试记录保留）。
- **验收标准（代码/自动化已达成）**：
  - [x] CRUD：创建/列表/详情/更新（改名/启用/语言/轮换 Key）/删除；重复 code 409；非法 code/协议/明文远程 http 400
  - [x] 无 Key：可保存配置，`hasCredential=false`、无 `keyHint`；`/test` → 409 `CONFIG_KEY_UNAVAILABLE`，不发上游请求
  - [x] 伪 Key：`/test` → 502 `AI_PROVIDER_AUTH_FAILED`，响应不含 Key/Bearer；DB 只存末 4 位 hint
  - [x] 正确 Key：`/test` → 200 `{ok:true, latencyMs, note}`；上游只收到 `GET /v1/models`，无请求体（未上传音频）
  - [x] 前缀隔离：同一 code 同时存在 AI 与 STT 凭据；删除/轮换 STT 不影响 AI 凭据；Dpapi 文件分目录
  - [x] V8 迁移：`voice_utterance` 无音频/blob 列且随 `chat_session` 级联删除；`interview_session.stt_provider_id` 外键 `SET NULL`
  - [x] 安全：响应/错误/日志不含 API Key；远程 baseUrl 强制 HTTPS（回环例外）；不新增 TTS/本地模型
  - [ ] **真实供应商验证（接口/费用/延迟/数据政策记录）**：未执行——当前环境无已批准的真实 STT Key，D10 数据出境未获确认；不得用本地桩冒充真实记录（见批次 79 “未执行项”）
- **测试**：`SttProviderEndpointTest`（9）、`SttCredentialPrefixTest`（3）、`InterviewSessionEndpointTest`（+sttProviderId 校验调整）；后端 697 passed、前端 471 passed、`typecheck` 通过、`verify` 8/8。
- **设计决策/偏差**：D-159（`stt_provider_id` + `voice_utterance` 与 `stt_provider` 同放 V8，避免 V9；TASK-085 直接使用）；D-160（连通性测试复用 OpenAI 兼容 `/models` 鉴权探测，不上传音频，避免测试产生转写费用；真实录音链路验证属 TASK-085/打包手工验收）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 79。

## B.17 TASK-085 完整任务卡（代码已完成）

- **任务 ID**：TASK-085
- **任务名称**：STT 适配器与转写接口（`/voice/stt`；`voice_utterance` 落库）
- **需求描述**：独立的 STT 协议适配器 SPI（不复用 LLM 适配器）；`POST /voice/stt` multipart 转写（≤5 MB、超时 30 s、失败可降级为文字输入）；音频**不落盘**；按面试留存策略把转写文本写入 `voice_utterance`。
- **技术实现**：
  - `stt/adapter/SttProtocol`、`SttProtocolAdapter`、`SttAudio`（toString 不含字节）、`SttRuntimeConfig`（toString 不含 Key）、`SttResult`；`OpenAiSttAdapter`：`POST {baseUrl}/audio/transcriptions`，内存构造 multipart（model=whisper-1、response_format=json、language、file），Bearer Key，默认超时 30 s（`app.stt.timeout-ms`）。
  - 错误映射：401/403 → `AI_PROVIDER_AUTH_FAILED`；429 → `AI_PROVIDER_RATE_LIMITED`；超时 → `AI_PROVIDER_TIMEOUT`；连接失败/中断 → `AI_PROVIDER_CONNECT_FAILED`；其他/坏 JSON/缺 text → `AI_PROVIDER_BAD_RESPONSE`；错误不含供应商响应体与 Key。
  - `SttAudioValidator`：≤5 MB（超限 413 `DOC_TOO_LARGE`）；MIME 白名单 webm/wav/ogg/mp3/m4a（不支持 415 `DOC_UNSUPPORTED_TYPE`）；魔数校验（不匹配/空/损坏 → 422 `PROFILE_PARSE_FAILED`）；文件名清洗；只处理内存字节。
  - `VoiceSttService`：校验 speaker（仅 USER）→ 解析 `interviewId`（404 不存在 / 409 已结束）→ 解析 `providerId`（请求参数优先，否则取会话 `stt_provider_id`；都没有 → 400）→ 供应商存在/启用/有凭据 → 适配器调用（**在事务之外**，ADR-009）→ 仅当会话留存策略为 `SAVE` 时在短事务写入 `voice_utterance`（session_id=chat_session.id、speaker=USER、text、duration_ms、edited=0）；`DISCARD` 不落任何转写行；没有 `interviewId` 时不落库。
  - `VoiceController`：`POST /voice/stt`（multipart：`audio` 必填；`interviewId`/`providerId`/`speaker` 可选）；`application.yml` 的 multipart `file-size-threshold` 由 0 改为 6MB，使 ≤5 MB 的上传保持在内存中，不写临时文件（音频零落盘）。
  - 响应：`{text, language, durationMs, persisted, utteranceId?, providerRequestId?}`（null 字段因全局 non_null 省略）。
  - 本任务不含前端录音 UI（属 TASK-086）；未新增 IPC、未申请麦克风权限、未做 TTS/本地模型。
- **验收标准（代码/自动化已达成）**：
  - [x] 正常：multipart 上传音频 → 上游收到 `POST /audio/transcriptions`（model=whisper-1、file、language）→ 返回文本/语言/时长/providerRequestId
  - [x] SAVE 留存：`voice_utterance` 写入 chat_session 维度、speaker=USER、文本、duration_ms、edited=0
  - [x] DISCARD 不留存：响应 `persisted=false`、未返回 utteranceId、`voice_utterance` 0 行
  - [x] 音频零落盘：数据目录无任何 `.webm/.wav/.ogg/.mp3/.m4a/.mp4` 文件；`voice_utterance` 无 audio/blob 列；multipart 阈值 6MB 保持在内存
  - [x] 超限 413 `DOC_TOO_LARGE`（>5 MB，上游未被调用）
  - [x] 不支持格式 415 `DOC_UNSUPPORTED_TYPE`；损坏/魔数不符 422 `PROFILE_PARSE_FAILED`
  - [x] 无凭据 409 `CONFIG_KEY_UNAVAILABLE`；供应商禁用 409 `AI_PROVIDER_DISABLED`；未指定供应商/空音频/非法 speaker 400
  - [x] 上游 401 → 502 `AI_PROVIDER_AUTH_FAILED`；429 → 429 `AI_PROVIDER_RATE_LIMITED`；500/坏 JSON/缺 text → 502 `AI_PROVIDER_BAD_RESPONSE`；超时 → 504 `AI_PROVIDER_TIMEOUT`
  - [x] 面试不存在 404；面试已结束 409 `INTERVIEW_SESSION_CLOSED`；未授权 401
  - [x] 只有 `providerId`（无 interviewId）时正常转写但不落库
- **测试**：`VoiceSttEndpointTest`（12）；后端 709 passed、前端 471 passed、`typecheck` 通过、`verify` 8/8。
- **未执行项 / 限制**：真实 STT 供应商联调（无真实 Key/D10 未确认）；前端录音与编辑确认 UI 属 TASK-086；真实麦克风录音手工验收属 TASK-086/091；音频是否“随请求临时落盘”由 multipart 阈值 + 内存校验保证（已由文件系统断言覆盖数据目录）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 80。

## B.18 TASK-086 完整任务卡（代码已完成）

- **任务 ID**：TASK-086
- **任务名称**：STT 语音输入工作台（录音/转写/编辑/确认提交）
- **需求描述**：在双角色文本工作台嵌入语音输入：用户显式点击后才请求麦克风；录音/暂停/继续/停止并转写；转写文本可编辑、可重录/丢弃；**只有用户确认后的文字才填入输入框并可提交**；权限拒绝/无设备/STT 失败可读提示并可继续文字输入；麦克风权限仅 `media`（且仅音频）+ 自身源；录音期间工作台与标题栏均显示可见“正在录音”。
- **技术实现**：
  - 主进程 `security/media-permission.ts`：`installMediaPermissionHandlers(session, isDev)` 注册 `setPermissionRequestHandler` 与 `setPermissionCheckHandler`；仅 `media` + 自身源（生产 `file://`，开发仅 `ELECTRON_RENDERER_URL` 的 origin）+ 纯音频（`mediaTypes` 含 `video` 即拒绝）；其他权限全部拒绝。`index.ts` 在 CSP 之后调用。
  - `composables/useVoiceIndicator.ts`：全局 ref；`AppTitleBar.vue` 在录音/暂停时显示「正在录音」（不可隐藏）。
  - `services/stt-api.ts`：`listSttProviders()`、`transcribeVoice(blob, {interviewId, providerId, speaker})`（FormData 上传 `audio`，不写 localStorage）。
  - `components/interview/VoiceInput.vue`：状态机 idle → requesting → recording ⇄ paused → transcribing → ready / error。
    - 仅显式点击「开始录音」才 `getUserMedia({audio:true})`（不请求摄像头）；MediaRecorder 优先 `audio/webm`；暂停/继续调用 `pause()/resume()`；停止后内存 Blob 上传 `/voice/stt`。
    - 转写文本显示在可编辑 textarea 草稿；`确认使用` 才 emit `confirmed`（草稿为空时禁用）；「重录」「丢弃」不 emit；错误状态可「重试转写/重录」且提示可继续文字输入。
    - 权限拒绝（NotAllowedError 等）/无设备（NotFoundError）/被占用（NotReadableError）/环境不支持 → 可读中文提示；卸载时停止音轨并清除指示；组件 toString 不含音频。
  - `InterviewView.vue`：创建表单新增可选「语音输入（STT 供应商）」下拉（仅列出已启用且有凭据的供应商；默认「不使用语音输入」）；选择后创建会话带 `sttProviderId` + `voiceEnabled:true`；仅当会话启用语音且有 STT 供应商且存在待作答位置时显示 `VoiceInput`；`@confirmed` 仅把文本填入输入框（不自动提交，用户仍需点击提交/发送）；转写结果本次不直接发送。
  - `services/interview-api.ts`：`InterviewSession`/`InterviewCreateInput` 增加 `sttProviderId`（及 `voiceEnabled`），创建请求透传。
  - 未新增 IPC、未新增数据库迁移、未做 TTS/本地模型/隐藏录音。
- **验收标准（代码/自动化已达成）**：
  - [x] 权限最小化：仅 media + 自身源 + 纯音频放行；video/混合/其他权限/非自身源/非 dev 的 localhost 全部拒绝（`media-permission.test.ts` 3 例）
  - [x] 初始不请求麦克风；显式点击「开始录音」才调用 `getUserMedia({audio:true})`（`voice-input.test.ts`）
  - [x] 可见录音指示：工作台内 `voice-recording-indicator`（正在录音 / 已暂停录音）+ 标题栏 `titlebar-recording`（E2E 断言）
  - [x] 暂停/继续：调用 MediaRecorder.pause/resume，指示持续可见并切换文案
  - [x] 停止并转写：multipart 上传 `/voice/stt`（FormData 含 audio/interviewId/providerId/speaker）；显示可编辑草稿
  - [x] 只有确认后的文字才提交：草稿编辑/点击确认前无 `confirmed`、无新消息；确认只 emit 并填入输入框；用户点击「提交回答」后才出现消息（E2E 断言确认后消息数不变）
  - [x] 权限拒绝 / 无设备 / STT 失败 → 可读错误提示，不崩溃，保留文字输入（单测各场景）
  - [x] 重录/丢弃不提交任何文本；草稿为空时确认按钮禁用
  - [x] 卸载/复位停止音轨并关闭指示
  - [x] 真实麦克风仅打包环境手工验收（本轮用假 MediaRecorder 走通真实前端+后端+本地桩上游链路）
- **测试**：`voice-input.test.ts`（9）、`media-permission.test.ts`（3）、`e2e/specs/voice.spec.ts`（1 passed）；后端 709 passed、前端 483 passed、`verify` 8/8。
- **未执行项**：真实麦克风录音（打包环境手工验收，参照 `docs/reports/VOICE-MANUAL-ACCEPTANCE.md` 待补）；真实 STT 供应商（无 Key/D10 未确认）；设置页「语音功能总开关」（默认关，属 TASK-087）；STT 供应商配置 UI（2026-12-26 已补：`SttProviderSettings.vue`，见 `docs/reports/ACCEPTANCE-0.2.0.md` 第 7 节）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 81。

## B.19 TASK-087 完整任务卡（代码已完成）

- **任务 ID**：TASK-087
- **任务名称**：语音隐私与留存（总开关默认关 + 留存联动清理 + 政策提示 + 发送范围说明）
- **技术实现**：
  - `V9__v02_voice_input_setting.sql`：新增设置键 `privacy.voiceInputEnabled='false'`（默认关闭）；`SettingKeys.DEFAULTS`/`SettingValidator` 同步（布尔校验；DEFAULTS 13 项）；后端计数类测试 12→13 同步。
  - 前端 `stores/settings.ts`：`DEFAULT_SETTINGS`/`SETTING_DEFAULTS` 增加 `privacy.voiceInputEnabled`（默认 false/'false'）；`SettingsView.vue` 隐私区新增「语音输入总开关」el-switch（默认关），说明：关闭时不请求麦克风；开启后仍需面试时显式选择 STT 供应商；“本地不保存音频 ≠ 供应商不保存音频”。
  - `InterviewView.vue`：进入页面加载设置；总开关关闭时不列出 STT 供应商且下拉禁用并提示“语音已关闭（请在设置中开启语音输入总开关）”；`voiceAvailable` 要求总开关开启；创建表单显示「语音发送范围」说明（录音只发给所选 STT 供应商转写；确认后的文字才发给当前 AI 供应商；不发送整份简历/JD 原文；本地不保存音频但供应商政策需自行核实）。
  - 留存联动：`POST /interview/sessions/{id}/finish` 的 DISCARD 删除 `chat_session`（外键级联 `chat_message`/`voice_utterance`/`interview_session`）；SAVE 保留。`VoiceSttService` 仅在 SAVE 时写 `voice_utterance`；音频零落盘由 TASK-085 的 `file-size-threshold: 6MB`、内存校验与数据目录扫描测试保证；`VOICE-MANUAL-ACCEPTANCE.md` 提供打包环境手工验收清单（含日志无音频/转写全文、权限拒绝等，状态待执行）。
  - E2E `voice.spec.ts` 先显式 PUT 设置开启总开关（默认关 → 开启）再走语音流程。
- **验收（代码/自动化）**：总开关默认 false（`SttProviderEndpointTest.voiceGlobalSwitchDefaultsOffAndCanBeEnabledThroughSettings`：PUT false→GET false→PUT true→GET true→复位；前端默认值断言）；关闭时无 VoiceInput/无 getUserMedia（`voiceAvailable` 依赖总开关；默认值测试）；DISCARD 结束无残留（`InterviewSessionEndpointTest` 原有断言 + `voiceUtteranceHasNoAudioColumnAndCascadesWithChatSession` 证明 voice_utterance 随 chat_session 删除）；音频零落盘（TASK-085 数据目录扫描）；发送范围说明存在（`data-testid="voice-send-scope"`）；E2E 1 passed（默认关 → 开启 → 语音确认 → 提交）。
- **测试**：后端 710 passed、前端 484 passed、`verify` 8/8、E2E voice 1 passed（本轮重跑）。
- **未执行项**：真实麦克风手工验收（清单 `docs/reports/VOICE-MANUAL-ACCEPTANCE.md` 待执行）；真实 STT 供应商/数据政策记录（无真实 Key / D10 未核实）；日志全文自动扫描（TASK-091）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 82。

## B.20 TASK-088 完整任务卡（代码已完成）

- **任务 ID**：TASK-088
- **任务名称**：双角色评价（证据化打分）
- **技术实现**：
  - `V10__v02_evaluation_role_snapshot.sql`：`interview_evaluation` 增加可空 `user_role` 列（ADR-024：评价必须携带 user_role 快照）。
  - `AnswerEvaluationEngine`：确定性五维度评价（不调用模型、不输出总分/百分比）：TECH_ACCURACY（技术准确性）、TECH_DEPTH（技术深度）、PROJECT_EXPRESSION（项目表达）、LOGIC（逻辑清晰）、JD_COVERAGE（JD 覆盖）。每个有分数（1–5）的维度必须带**逐字来自被评价回答**的 `quote`；找不到可引用依据 → `score=null` 并给出拒评原因（无依据不给分）；全部无依据时 `refused=true`、notice 说明拒评。JD_COVERAGE 仅在面试绑定岗位且有可用要求（非 REJECTED/DELETED）且回答涉及技能时评分，否则拒评。
  - `InterviewEvaluationService`：`POST /interview/sessions/{id}/evaluations` 评价最近的“候选人式回答”——由 `user_role` 决定：CANDIDATE → `chat_message.role='user'`（我（候选人））；INTERVIEWER → `chat_message.role='assistant'`（AI（模拟我））；响应带 `userRole` 快照、`evaluatedMessageRole`、`evaluatedSpeaker`、`turnNo`（第几个候选人式回答）。按 `(interview_id, turn_no)` 全量替换五维度行（幂等）；无回答 → 400；面试不存在 → 404。
  - `InterviewController` 增加 `/sessions/{id}/evaluations`。
  - 测试：`InterviewEvaluationEndpointTest`（5）；`MigrationScriptsTest` 迁移排序改为按版本号数值（V10 不再因字典序排到 V2 前）。
- **验收（代码/自动化）**：有据给分（≥4 维度有分数，所有有分维度 quote 均为回答的子串；已确认 Redis 要求时 JD_COVERAGE 有分）；无依据拒评（“不知道” → 全维度 score/quote 为空、拒评 notice、DB 5 行 score NULL）；两角色差异（CANDIDATE 评价 user 消息/我（候选人）；INTERVIEWER 评价 assistant 消息/AI（模拟我）；DB user_role 快照对应）；无回答 400、不存在 404；重复评价同题仅 5 行、下一回答 turnNo=2 两份并存；响应不含 totalScore/overall/percent。
- **测试**：后端 715 passed、前端 484 passed、`verify` 8/8。
- **未执行项**：评价的“技术准确性”语义正确性（真值判断）仍为确定性启发式，不是知识判定；评价 UI 展示/报告属 TASK-089/090；本轮无 UI/E2E 变更，未重跑 E2E。
- **证据**：`TEST-REPORT-V0.1.md` 批次 83。

## B.21 TASK-089 完整任务卡（代码已完成）

- **任务 ID**：TASK-089
- **任务名称**：训练报告与建议
- **技术实现**：
  - `TrainingReportService` + `TrainingReportResponse`：`GET /interview/sessions/{id}/report` 确定性生成单场报告（不调用模型）：只消费已保存的 `interview_evaluation`（TASK-088）与回答原话，带 `title`/`userRole`/`status`/`evaluatedTurns`/`empty`/`notice`。
    - `evaluations`：按 `turn_no` 分组列出五维度结果（分数+原话+理由）。
    - `blindSpots`：仅来自**实际低分**（score ≤ 2）维度，含 topic/dimension/score/evidence（原话）/reason；不虚构。
    - `gaps`：来自拒评维度（全维度无依据 → “回答依据”；未覆盖岗位要求 → “岗位要求覆盖”；其他无依据维度）。
    - `suggestions`：按顺序（order 1..n）给出具体主题+动作+原因；盲区优先，其次缺口；无问题时给出巩固建议（有岗位 → 首个岗位技能；无岗位 → 综合表达）。
    - `nextRound`：顺序主题列表——优先岗位要求技能（MUST→NICE 等顺序去重，最多 5），其次盲区主题、缺口主题；无则给“综合表达/项目复盘”。空场次或无评价 → `empty=true`、明确 notice、所有列表为空（不编造）。
    - 无总分/百分比/趋势字段；notice 说明不虚构趋势。
  - 调整 `AnswerEvaluationEngine` 评分基线（项目表达与逻辑基础分 2→1），使部分回答可落到 ≤2 分，从而让报告“盲区来自实际低分”有真实数据来源（仍保持：每个有分维度必须带 quote）。
  - `InterviewController` 增加 `GET /interview/sessions/{id}/report`。
  - 测试：`TrainingReportEndpointTest`（6）。
- **验收（代码/自动化）**：空场次明确提示且空列表；有回答未评价提示先评价；低分回答→盲区带原话证据（如“项目行动与结果表达”2 分）、拒评回答→缺口“回答依据”、建议顺序连续且主题/动作/原因非空、下一轮以岗位要求 Redis/Kafka 开头；好回答不虚构盲区/缺口；INTERVIEWER 报告带 user_role 快照且基于 assistant 回答；不存在 404；响应不含 totalScore/percent/trend。
- **测试**：后端 721 passed、前端 484 passed、`verify` 8/8（Maven 离线模式 `MAVEN_ARGS=-o` 绕过偶发网络元数据卡住）。
- **未执行项**：报告 UI、导出、评价 UI 入口；报告不经模型润色（确定性）；真实 STT/麦克风验证同前；本轮无 UI/E2E 变更、未重跑 E2E。
- **证据**：`TEST-REPORT-V0.1.md` 批次 84。

## B.22 TASK-090 完整任务卡（代码已完成）

- **任务 ID**：TASK-090
- **任务名称**：历史训练记录与对比
- **技术实现**：
  - 后端 `TrainingHistoryService` + DTO（`TrainingHistoryItem`、`TrainingComparisonResponse`）：`GET /interview/sessions` 历史列表（按 `started_at DESC,id DESC`；含 title、userRole、status、transcriptRetention、startedAt/endedAt、evaluatedTurns、hasReport；仅返回仍存在的 chat_session+interview_session 连接行）；`GET /interview/sessions/compare?left&right` 返回两份已保存报告 + notice（不计算差值/不绘制进步曲线）。参数缺失或 ≤0 → 400；任一记录不存在/已删除 → 404。
  - 前端 `interview-api.ts` 增加评价/报告/历史/对比 API 与类型；新增 `views/TrainingHistoryView.vue`（路由 `/training-history`、侧栏「训练记录」）：历史列表、逐条「生成评价」「查看报告」、选择训练 A/B 并列对比（两列展示盲区/缺口/建议/下一轮主题及原话；notice 明确“不计算分数差值、不绘制进步曲线”）。
  - 测试：`TrainingHistoryEndpointTest`（5）、`training-history.test.ts`（2）、`ui.test.ts` 路由断言加 `/training-history`。
- **验收（代码/自动化）**：历史倒序与评价计数/报告标记；删除会话（`DELETE /chat/sessions/{id}`）后历史列表无该记录、评价行级联删除、对比/报告 404；对比返回 left/right 两份报告且响应无 trend/delta/improvement/percent/scoreChange/growth；缺参/非法参数 400；空历史空列表；未授权 401；前端空态与对比渲染/请求参数测试通过。
- **测试**：后端 726 passed、前端 486 passed、`typecheck` 通过、`verify` 8/8（`MAVEN_ARGS=-o`）。前端 bundle 合计 1891.9 KB / 1900 KB（接近预算上限，后续新增前端代码需注意）。
- **未执行项**：本轮未跑 E2E；真实 STT/麦克风验证同前；未按维度计算进步曲线（按需求不虚构）。
- **证据**：`TEST-REPORT-V0.1.md` 批次 85。
---

# 附录 C：V0.3 Epic — TASK-092 Electron 悬浮窗技术验证（2026-12-29）

> 追加式：本节不改 V0.1 的 TASK-001～064 与 V0.2 的 TASK-065～091 任何记录；冻结基线 `_design-baseline.md` 未改。V0.3 方向（双模式 Training Mode + Copilot Mode、桌面体验优先）来自 2026-12-29 任务输入；本任务只做悬浮窗技术验证，不提前开发快捷键、系统音频采集、实时 AI 回答或完整双模式业务。

## C.1 状态总表

| 任务 | 名称 | 阶段 | 状态 |
|---|---|---|---|
| TASK-092 | Electron 悬浮窗技术验证（点击穿透开关与恢复 + 生命周期自动化验证） | V0.3 验证 | **DONE（2026-12-29）** — 自动化验证通过；用户本人 2026-12-29 确认完成 Windows 人工验收（本机辅助 20 PASS / 1 NOT_VERIFIED；用户未提供逐项细节/截图，待补） |
| TASK-093 | 全局快捷键与辅助状态增强（悬浮窗显隐 / 点击穿透恢复 / 暂停恢复辅助 / 冲突检测与自定义） | V0.3 | **草案（未开工；待评审/Lead 决策）** |

**统计**：TASK-092 = DONE（2026-12-29，自动化通过 + 用户确认人工验收完成；逐项人工证据待补）；TASK-093 = 草案（未开工、待评审）；不计入 V0.2 的 27 项。

## C.2 TASK-092 完整任务卡

- **任务 ID**：TASK-092
- **任务名称**：Electron 悬浮窗技术验证（V0.3）
- **需求描述**：在不破坏现有主窗口的前提下验证独立 BrowserWindow 悬浮窗：独立显示、alwaysOnTop、setOpacity、拖动、隐藏/恢复、setIgnoreMouseEvents 点击穿透及恢复、主窗口与悬浮窗独立生命周期、应用退出清理；不引入第三方依赖；不修改 Java 后端；不接真实 AI/麦克风。
- **既有实现复用（V0.1 TASK-043/044/050/051/056）**：`electron/main/windows/floating-window.ts`（独立 frameless BrowserWindow、520×420、范围 380×260–900×720、skipTaskbar:false、默认 alwaysOnTop、关闭即隐藏 hide 不销毁、几何持久化 window-state.json、page-title-updated 固定标题「Interview Copilot — AI 辅助」、退出时 destroy）；`ipc/window.ts` 的 toggle-floating / set-always-on-top / set-opacity（现有）；`FloatingView.vue` / `FloatingToolbar.vue` / `FloatingInput.vue` / `FloatingLayout.vue`；`FloatingSettings.vue`（不透明度/置顶实时预览）；`main-window.ts` 主窗口；`index.ts` before-quit 清理。
- **本次新增（缺失项）**：
  - `packages/shared/src/ipc.ts`：`IPC.windowSetIgnoreMouseEvents = 'icp:window:set-ignore-mouse-events'`；加入 `INVOKE_CHANNELS`（17→18）；`SetIgnoreMouseEventsPayload{ignore:boolean}`、`IgnoreMouseEventsResult`、`IcpApi.window.setIgnoreMouseEvents`。
  - `electron/preload/index.ts`：白名单方法 `setIgnoreMouseEvents(payload)` → `ipcRenderer.invoke(IPC.windowSetIgnoreMouseEvents, payload)`；不暴露 ipcRenderer/Node。
  - `electron/main/windows/floating-window.ts`：新增模块级 `ignoreMouseEvents`（默认 false，不持久化）；`setFloatingIgnoreMouseEvents(ignore)`（仅悬浮窗；窗口未创建时只记录并返回 false；已创建则调用 `setIgnoreMouseEvents(ignore)` 并返回 true）；创建与 `showFloatingWindow()` 时套用；`floatingWindowState()` 增加 `ignoreMouseEvents`。
  - `electron/main/ipc/window.ts`：handler 仅接受 `ignore: boolean`，否则返回 `{ok:false, code:'INVALID_ARGUMENT'}`（不抛异常）；成功 `{ok:true, ignore, applied, target:'floating'}`。不接收字符串命令、不接受路径/程序/参数，不扩大为系统命令执行。
  - `src/components/settings/FloatingSettings.vue`：新增「点击穿透（技术验证）」`el-switch`（`data-testid="floating-ignore-mouse-switch"`）；调用新 IPC；`applied:false` 时提示「悬浮窗尚未打开：点击穿透将在悬浮窗创建时生效」；不写入设置项/localStorage。
- **验收标准**：
  - [x] 独立 BrowserWindow、主窗口与悬浮窗共存（既有 + E2E-WIN-001 / E2E-V03-001 / E2E-V03-002）
  - [x] 多次 toggle 不重复生成；悬浮窗单实例（E2E-V03-001：4 次 toggle 始终 1 个 `#/floating` 窗口；UT-WIN-003 单实例）
  - [x] alwaysOnTop / setOpacity 既有自动化（`FloatingSettings` 单测、E2E-FLOAT-003）**注**：全屏独占游戏占前台时 Windows 的 `isAlwaysOnTop()` 可返回 false（纯 Electron 探针复现），未作为失败依据；正常桌面下通过
  - [x] 隐藏/恢复（E2E-V03-001 显示→隐藏→显示→隐藏；E2E-WIN-001；既有）
  - [x] 拖动区静态验证：FloatingToolbar `icp-drag`、按钮/输入区 `icp-no-drag`、CSS `-webkit-app-region`（UT-FLOAT-003 + E2E-V03-001 computed style）；**真实鼠标拖动未自动化 → 人工验收**
  - [x] 点击穿透切换：IPC 契约/校验/恢复（E2E-V03-002）、主进程状态套用（UT-WIN-003 3 例）、设置页开关（UT-SETUI-001 +2 例）；**真实鼠标点击穿过悬浮窗为 Windows 人工验收**
  - [x] 主窗口关闭时的处理：关闭主窗口后悬浮窗存活、应用继续，从悬浮窗 `openMain` 可重建主窗口（E2E-V03-003）；无悬浮窗时 window-all-closed → app.quit（既有逻辑）
  - [x] 应用退出清理：`before-quit` 销毁托盘/悬浮窗 → backend.stop → app.exit；E2E fixture `launched.close()` 断言无残留；E2E-PROC-001 强杀 Electron 主进程后 Java 经 `ICP_PARENT_PID` 守护退出（AUD-06）
  - [x] IPC 权限边界：仅 boolean + 仅悬浮窗；preload 白名单与 `INVOKE_CHANNELS` 完全一致（ipc-contract 18 通道断言）
  - [x] 现有 V0.2 测试不回归：`npm run verify` 8/8（后端 730 passed、前端 499 passed / 45 文件、typecheck 通过、bundle 1907 KB / 1910 KB）
  - [x] **Windows 人工验收（2026-12-29，用户本人完成）**：用户明确确认「Windows 人工验收已由用户完成」→ 归档于报告 §11，据此关闭 TASK-092；**用户未提供逐项结果/环境/截图（待补）**。另本会话自动化 + Win32 只读探针记录 20 PASS / 1 NOT_VERIFIED（报告 §10；真实鼠标拖动/点击穿透由用户人工完成覆盖该 NOT_VERIFIED 项）
- **自动化测试**：`floating-ignore-mouse.test.ts`（3，主进程状态）；`settings-ui.test.ts`（新增 2，点击穿透开关/未打开提示）；`floating-components.test.ts`（新增 1，拖拽区静态检查）；`ipc-contract.test.ts`（通道 17→18 + 新通道白名单断言）；E2E `floating-v03.spec.ts`（3 passed）。全量 E2E 结果见报告。
- **冲突（已报告，未改基线/ADR）**：
  1. 冻结基线 §5 的 IPC 表是 V0.1 表，不含新通道；按 `ARCHITECTURE.md` §7.3 新 IPC 流程增量登记到 `docs/ELECTRON.md`（不改基线正文）；既有先例：TASK-048 `windowSetNativeTheme`、TASK-052 `appOpenLogDir` 亦为基线表外通道。
  2. 主窗口关闭语义文档相互冲突：`TASK-PLAN.md:2151`（TASK-047）与 `PRD FR-002 设计补充` 称「主窗口关闭=退出整机应用」；`ELECTRON.md:637/640` 称 `tray.enabled=true` 时关闭=隐藏、window-all-closed 不退出；**实际代码**是主窗口 close 直接销毁（无 preventDefault/hide）；若悬浮窗仍存在（隐藏或可见），window-all-closed 不触发 → 应用继续运行、悬浮窗存活，可通过悬浮窗「主窗口」按钮或托盘「显示主窗口」重建；若悬浮窗不存在，window-all-closed → app.quit。TASK-092 未改变此行为，仅用 E2E-V03-003 记录实际行为；需在后续任务由 Lead 决定统一哪份文档/行为。
  3. `ELECTRON.md` §二层校验表写「set-always-on-top / set-opacity 发起窗口必须是悬浮窗」，但实际代码允许主窗口（设置页）调用；既有文档-实现偏差，已在 2026-12-29 工程审查中修正文档（见 `docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md`）。
- **未执行 / 限制（TASK-092 结项时）**：本会话因 systemInput=false 未执行真实系统级鼠标拖动、真实物理点击/滚轮穿透；该两项已由用户本人 2026-12-29 确认完成（报告 §11；逐项细节未提供，待补）；其余本机验收辅助记录见报告 §10；未做打包（0.2.0 未发布）；未改 Java 后端；未接真实 AI/STT/麦克风；未新增加速度快捷键；未实现完整双模式业务。
- **证据**：`docs/reports/TASK-092-FLOATING-VALIDATION.md`；自动化命令与结果见该报告。
## C.3 TASK-093 任务卡草案（2026-12-29，未开工、待评审）

> **状态：草案，不实施。** 编号检查：`TASK-093` 在 TASK-PLAN/PROJECT-STATUS/reports 检索为 0 处占用（下一个可用编号）。设计全文与证据见 `docs/reports/V0.3-ENGINEERING-AUDIT-2026-12-29.md` §9；此处登记范围以便评审。
> 依赖：TASK-043（悬浮窗）、TASK-044（floating UI）、TASK-045（globalShortcut）、TASK-046（录制/校验）、TASK-047（托盘）、TASK-048/052（IPC 登记先例）、TASK-092（已 DONE）；如涉及主窗口关闭/隐藏后的恢复路径，另需 Lead 批准 ADR-027。不实现实时 AI、音频采集、OCR、键鼠注入、隐藏/规避。

- **任务 ID**：TASK-093
- **任务名称**：全局快捷键与辅助状态增强（悬浮窗显隐 / 点击穿透恢复 / 暂停恢复辅助 / 冲突检测与自定义）
- **需求描述**：扩展现有 globalShortcut 动作注册表（当前硬编码 `toggle_floating`、`quick_send`），新增：
  1. 保留 `toggle_floating` 显隐悬浮窗（既有）。
  2. 新增 `restore_interaction`（“恢复悬浮窗交互”）：`setFloatingIgnoreMouseEvents(false)`，悬浮窗存在时显示并聚焦；托盘菜单新增对应可发现项；建议默认 `CommandOrControl+Alt+R`（需实机验证冲突，可自定义）。新增只读状态查询 IPC（如 `icp:window:get-floating-state`，含 ignoreMouseEvents/exists/visible 等）与状态变更事件（或等价的挂载时查询），修复主窗口重开后设置页开关与主进程实际穿透状态不同步的问题。
  3. 新增 `toggle_assist_pause`（“暂停/恢复辅助”）：主进程唯一 `assistPaused` 状态；托盘“暂停辅助/恢复辅助”动态项、悬浮窗统一 header 的可见“已暂停辅助”标识（双顶栏统一见审查报告 §7）、`icp:event:assist-state` 广播；本任务无音频/推理管线，只建立状态、可见指示和未来采集/推理的 gate，**不实现实时 AI/音频**。
  4. 冲突检测：继续使用 `validateAccelerator` + `globalShortcut.register` 失败返回 `{ok:false, reason:'conflict', conflict}` 的流程；同应用两动作抢同一组合键也必须判冲突；失败保留原注册、不写设置、UI 可见冲突；非法 accelerator 返回 `reason:'invalid'`。
  5. 用户自定义：`ShortcutSettings.vue` 的 `ACTIONS` 不再硬编码两项；新增设置键（建议 `ui.shortcut.restoreInteraction`、`ui.shortcut.toggleAssistPause`），同步 `SettingKeys`/`SettingValidator`/前端 `SETTING_DEFAULTS`/`SHORTCUT_SETTING_KEYS`/`SHORTCUT_LABELS`/`accelerator.ts`/`ipc.ts` 的 `ShortcutAction`，并新增 **V11 迁移**；录制/Esc 取消/恢复默认/保存回滚沿用现有流程。
  6. 注销与退出清理：`disposeShortcuts()`/`before-quit` 覆盖所有动作（不再只是两个动作的循环）；退出后无按键占用；重启按设置重新注册；`list()` 返回实际注册状态（含 `registered:false` 的冲突状态）。
  7. 托盘状态同步：`tray.ts` 目前只在创建时 `setContextMenu` 一次；状态变化（快捷键/设置页/悬浮窗点击穿透变化）时重建/更新菜单；新增项不引入任何隐藏/伪装能力。
  8. Windows 实际运行验收（人工）：其他应用焦点时全局键触发；冲突提示与原键回退；自定义→重启保持；穿透开启+主窗口关闭（含 `tray.enabled=false`）→恢复快捷键可恢复悬浮窗交互；暂停状态在主窗口/悬浮窗/托盘一致且可见；退出后按键已释放。
- **验收标准**：新动作在单测/集成/E2E 与 Windows 人工清单中均可验证；`INVOKE_CHANNELS`/`EVENT_CHANNELS` 与 preload 白名单一致（新 IPC 更新 `ipc-contract.test.ts`）；冲突/非法/重复不写设置；退出注销全部动作；`npm run verify` 与全量 E2E 通过；人工结果归档（未执行不得写通过）。
- **明确不在本任务**：实时 AI 回答、音频采集、OCR、键鼠注入、隐藏/规避、完整 Copilot Mode 业务；主窗口关闭语义代码实现（ADR-027 批准后独立任务）、双顶栏统一 UI（建议独立小任务）。
- **风险**：默认快捷键可能在用户机器上与其它应用冲突（必须用现有冲突 UI 暴露与回退）；新增设置键需 V11 迁移；当前 bundle 合计 1907/1910 KB（余 3 KB），新增 UI 前必须先评估/优化，不得默认提高上限（审查报告 §4）。

---

# 附录 D：V0.3 — TASK-096-A 本地实时 STT 技术验证（第一阶段，2026-12-29）

> 状态：**STAGE-1 REVIEW PENDING（第一阶段检查报告已提交，等待审核）**。完整报告：`docs/reports/TASK-096-A-LOCAL-STT-VALIDATION.md`。
> 编号：`git grep -n -i 'task-096\|096-a\|local-stt' HEAD` 当前 0 命中；原有 TASK-096 记录在当前仓库缺失，本任务按用户给定名称 **TASK-096-A** 登记（不改动任何已有编号）；编号归属待 Lead 确认。

| 任务 | 名称 | 阶段 | 状态 |
|---|---|---|---|
| TASK-096-A | 本地实时 STT 技术验证（sherpa-onnx Windows CPU Sidecar） | V0.3 技术验证 | **STAGE-1 REVIEW PENDING**：检查/研究/选型完成；模型下载、安装、真实麦克风识别、性能、离线验证均 NOT TESTED |

## D.1 第一阶段结论（只读检查 + 官方研究，未安装、未运行）

- 环境：Windows 11（10.0.26300）x64；i7-12700H（14C/20T）、16 GB RAM；RTX 3060 Laptop（驱动 591.86）但**无 CUDA Toolkit**；Python 3.11.9 + venv；pip 列表中没有 sherpa-onnx / onnxruntime / websockets / sounddevice；C: 余 16.5 GB。
- 官方：`k2-fsa/sherpa-onnx` master `46cd86d3a925ef7b6e7acad0a12832d5f933615b`，软件版本 **v2.0.4**（2026-12-09），**Apache-2.0**；PyPI `sherpa-onnx 2.0.4` / `sherpa-onnx-core` / `sherpa-onnx-bin` 均 Apache-2.0 声明；CPU wheel 支持 Windows x64 + Python 3.11；官方 CPU 安装方式 `pip install sherpa-onnx sherpa-onnx-bin`。
- 首选候选：**`csukuangfj/sherpa-onnx-streaming-zipformer-bilingual-zh-en-2023-02-20`** 流式双语模型（HF sha `98590b7e…`，release 归档 487.6 MiB，Apache-2.0 声明于转换仓库、上游 `pfluo` 模型卡与 README）。
- 备选（未首选，许可证来源待核实）：`…streaming-zipformer-zh-int8-2025-06-30`（126.5 MiB，Apache-2.0 声明，但上游 `yuekai/…` gated 且无 license 元数据）。
- **关键风险**：官方 `python-api-examples/streaming_server.py` 的 `websockets.serve(..., host="", port=port)` 默认监听**所有网卡**，不符合 Sidecar 只监听回环的要求；阶段 2 必须用仅绑定 `127.0.0.1` 的临时副本并用连接表验证。官方 server 消息 `{"text","segment"}` 无显式 `is_final` 字段，需要定义并记录判断方式。
- **架构冲突**：ADR-025（V0.2）排除 WebSocket/全双工与本地模型；本任务方向（独立 Python Sidecar + 本机 WebSocket + 本地 sherpa-onnx 流式模型）与其冲突 → 新增 ADR（建议 ADR-028）由 Lead 批准；本轮未改旧 ADR/基线。
- **GPU：NOT VALIDATED**（有硬件、无 CUDA Toolkit、未运行）；**Phase 1 未下载模型/wheel、未安装依赖、未用真实麦克风、未运行推理**。

## D.2 第二阶段（等待审核批准后才执行；本轮 NOT RUN）

1. 独立临时目录 `C:\icp-env\tmp\task096a\` + `py -3.11 -m venv`；venv 内 `pip install --no-cache-dir sherpa-onnx==2.0.4 sherpa-onnx-bin==2.0.4 sherpa-onnx-core==2.0.4 websockets sounddevice`；`pip freeze`、许可证清单。
2. 下载官方模型 release、SHA256、解压到临时目录；不写入仓库/正式数据目录。
3. 临时 loopback-only Sidecar（仅把 host 改为 `127.0.0.1`，记录 diff）；CPU 显式 `--provider cpu`；确认 `Get-NetTCPConnection` 仅监听 127.0.0.1。
4. 真实麦克风（用户本人）中文、中英混合、技术术语、正常/较快语速、短停顿、长句、连续多轮、异常恢复；记录原始 JSON 消息序列与时间戳。
5. 性能：首个 Partial 延迟、Final 延迟、RTF、CPU、内存、模型加载时间、连续运行稳定性、模型/依赖实际大小；未测量不填数。
6. 离线验证：断网后启动/识别/检查无外联；若不能安全断网则 NOT TESTED。
7. GPU 如需验证，另行报告安装 CUDA 版 wheel 的必要性并获批准。
8. 只写临时验证报告与临时文件；**不改生产代码/依赖/数据库/正式 STT Adapter/启动流程**。

**审核需确认**：是否批准阶段 2 的模型下载、venv 安装与运行；是否接受首选模型与 Apache-2.0 初筛；是否允许使用真实麦克风（用户本人参与）；关于“记录实际音频”与“不持久化原始音频”的取舍（报告 §8 建议默认不存音频文件，经另行批准才可短期保存并删除）；是否新增 ADR-028；TASK-096-A 编号归属。
