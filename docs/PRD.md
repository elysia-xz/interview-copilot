# Interview Copilot 产品需求文档（PRD）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


> 本文档定义 Interview Copilot V0.1 的产品需求，服从 [`docs/_design-baseline.md`](./_design-baseline.md)（唯一事实来源）。文中出现的端口、路径、版本、表名、API、错误码、IPC 通道、环境变量、任务 ID 均与基线逐字一致；基线未覆盖而本文确需补充的细节，一律以 `> 设计补充：…` 标注，不构成对基线的偏离。如与基线冲突，以基线为准，并按基线 §14 登记 ADR 后同步修订本文。引用约定：本文中"基线 §x"指 `_design-baseline.md`；"本文 §x"或未加"基线"限定的 §x 指本 PRD 章节。

| 项目 | 内容 |
|---|---|
| 文档版本 | v0.1（评审稿） |
| 文档状态 | 评审中 |
| 文档日期 | 2026-11-30 |
| 产品版本 | 0.1.0（V0.1） |
| 适用平台 | Windows 10 21H2+ / Windows 11，x64（Win10 为兼容目标，未实测；见本文 §1.4） |
| 唯一事实来源 | [`_design-baseline.md`](./_design-baseline.md) v0.1.0（冻结候选，2026-11-30） |
| 文档责任 | 产品负责人（PRD 维护）；技术负责人（Lead）评审 |
| 评审范围 | 产品、研发、测试、安全评审 |
| 文档目的 | 作为 V0.1 需求基线、验收依据与 V0.2+ 路线图输入 |

## 关联文档

| 文档 | 路径 | 与本文的关系 |
|---|---|---|
| 设计基线（唯一事实来源） | [`_design-baseline.md`](./_design-baseline.md) | 本文全部硬约束的上位依据，冲突时以此为准 |
| 任务计划 | [`TASK-PLAN.md`](./TASK-PLAN.md) | TASK-001–TASK-064 全量任务、依赖与 Sprint 0–4 排期；本文 §6 引用其范围 |
| 架构设计 | [`ARCHITECTURE.md`](./ARCHITECTURE.md) | 本文功能需求的技术落地方式与模块边界 |
| 数据库设计 | [`DATABASE.md`](./DATABASE.md) | 本文 §3.5/§3.6 的 DDL、字段字典与迁移策略 |
| ER 图 | [`ER-DIAGRAM.md`](./ER-DIAGRAM.md) | 本文 §3.5 实体关系与未来实体（虚线/标注） |
| API 文档 | [`API.md`](./API.md) | 本文 §3.4/§3.11/§3.12 的端点、SSE 协议与错误码细节 |
| AI 集成 | [`AI-INTEGRATION.md`](./AI-INTEGRATION.md) | 本文 §3.8/§3.9 的适配器接口、协议细节与提示词模板全文 |
| Electron 桌面端 | [`ELECTRON.md`](./ELECTRON.md) | 本文 §3.2/§3.3/§3.7/§3.13/§3.14 的进程、IPC、窗口与快捷键细节 |
| 安全设计 | [`SECURITY.md`](./SECURITY.md) | 本文 §2.6/§4.2 的威胁模型、密钥生命周期与红线落地 |
| 开发指南 | [`DEVELOPMENT.md`](./DEVELOPMENT.md) | 本文 §3.1 的环境、命令与目录说明 |
| 测试计划 | [`TEST-PLAN.md`](./TEST-PLAN.md) | 本文全部验收标准对应的测试用例（UT/IT/E2E-xxx）与覆盖率门槛 |
| 部署交付 | [`DEPLOYMENT.md`](./DEPLOYMENT.md) | 本文 §3.18/§4.5 的构建流水线、安装包、卸载与故障排查 |
| 变更记录 | [`CHANGELOG.md`](../CHANGELOG.md) | V0.1 版本变更（Sprint 4 交付） |

## 版本记录

| 版本 | 日期 | 状态 | 变更摘要 | 作者 |
|---|---|---|---|---|
| v0.1 | 2026-11-30 | 评审稿 | 首次成稿：产品概述、授权声明、18 项功能需求（FR-001–FR-018）、非功能需求、信息架构、V0.1 范围与 V0.2+ 路线图、风险与合规、成功指标 | 产品负责人 |

## 目录

1. 产品概述
2. 使用场景与授权声明
3. 功能需求（FR-001–FR-018）
4. 非功能需求
5. 信息架构与页面清单
6. 版本范围与里程碑
7. 产品风险与合规
8. 附录

---

## 1. 产品概述

### 1.1 产品定位

Interview Copilot 是一款**本地优先、透明合规的 Windows 桌面端 AI 面试问答与训练辅助工具**。它把"用户自己的 AI 供应商账号（OpenAI、DeepSeek、Anthropic、Google Gemini 或自定义 OpenAI 兼容端点）"统一接入一个桌面应用，使用户可以在主窗口或悬浮窗中完成面试问答练习、知识点讲解、解题思路讨论与面试经历沉淀。

产品定位的三条底线：

1. **透明**：窗口常显产品名与"AI 辅助"标识，用户随时可显示/隐藏悬浮窗；不隐藏进程、不伪装窗口标题。
2. **合规**：只用于 AI 模拟面试、获得面试方/考试方明确授权的实时辅助、AI 笔试训练与个人知识沉淀；**不做**任何隐藏使用、规避监考、欺骗考官的能力（详见 §2.6）。
3. **本地优先**：会话、设置、模型配置全部保存在本机 SQLite（`data/interview-copilot.db`）；API Key 保存在 Windows 凭据管理器；V0.1 无账号体系、无云同步、无遥测上报。

它不是"面试作弊器"，也不是"代考工具"。产品不提供、也永不会提供进入他人考试/面试系统、读取他人屏幕、绕过监考的能力。

### 1.2 目标用户画像

> 设计补充：基线 §0 给出了允许场景，但未展开用户画像；以下画像用于需求优先级与文案设计，不引入新的产品范围。

**画像 A：校招求职者（应届生 / 毕业 2 年内）**
- 典型诉求：八股文知识点（JVM、网络、数据库、操作系统）、项目经历复盘、行为面试（STAR）表达打磨。
- 使用方式：校招季集中 1–3 个月高频使用；预算敏感，倾向 DeepSeek 等低成本供应商或学校/公司提供的兼容端点。
- 关键痛点：检索资料分散、答案组织慢；希望"问一句就得到结构化讲解"，并能复制答案到自己的笔记。
- 成功体验：首次配置 ≤3 分钟（可用性测试口径）；首字延迟见 NFR-PERF-04；答案可复制、可在历史会话中回看。

**画像 B：社招求职者（1–10 年经验）**
- 典型诉求：业务/架构/管理类问题、多模型交叉验证（同一问题用不同模型对比）、面后复盘。
- 使用方式：在职备考，使用时间碎片化；重视隐私（不希望简历、项目细节被无关云端记录）；工作机可能无法安装开发工具。
- 关键痛点：多供应商切换成本高、Key 管理不安全、缺少统一历史记录。
- 成功体验：多供应商/多模型统一管理、Key 只进 Windows 凭据管理器、悬浮窗在练习/通话场景中随时呼出。

**画像 C：笔试训练者（技术笔试 / 在线测评备考者）**
- 典型诉求：算法与计算机基础题的解题思路讲解、知识点查漏补缺。
- 使用方式：V0.1 阶段仅以问答方式使用（`scene=QA`）；专项笔试训练（题库、计时、判题）属 V0.3，不在 V0.1 范围。
- 关键痛点：希望"讲解思路"而非"给答案"，需要能追问、能回看。
- 成功体验：追问上下文连贯（默认携带最近 20 条 `COMPLETED` 消息）、代码块高亮、答案可复制。

**画像 D（次要）：面试教练 / 转行者**：用于模拟提问与讲解，使用方式与画像 A/B 一致，不单独设计功能。

### 1.3 核心价值

| 价值点 | 说明 | 对应需求 |
|---|---|---|
| 一个入口，多模型 | 内置 OpenAI、DeepSeek、Anthropic、Google Gemini 与自定义 OpenAI 兼容端点，统一模型选择与流式问答 | FR-008、FR-009 |
| 安全地管理密钥 | Key 只写入 Windows Credential Manager（写入失败默认不保存，仅经用户明确确认后降级 DPAPI，ADR-019），渲染/主进程/数据库/日志均无明文 | FR-010 |
| 低干扰的面试配合 | 悬浮窗 + 全局快捷键，可在不切走当前窗口的情况下提问、查看流式回答 | FR-013、FR-014 |
| 本地沉淀 | 会话与消息存本机 SQLite，可搜索/置顶/归档/删除，卸载默认保留数据 | FR-005、FR-015 |
| 透明可核查 | 常显产品名与"AI 辅助"标识、可见窗口、可随时隐藏；不启用 `setContentProtection` | §2.6、§4.2 |
| 可交付的桌面体验 | 内置 JRE、Electron 托管 Java 服务、NSIS 安装包、退出无残留进程 | FR-007、FR-018 |

### 1.4 首发平台与系统要求

| 项目 | 要求 | 依据/说明 |
|---|---|---|
| 操作系统 | Windows 11；Windows 10 21H2（10.0.19044）及以上 | 当前开发机实测环境为 Windows 11 专业版 10.0.26300，64 位；Windows 10 为 V0.1 兼容目标（未实测） |
| CPU 架构 | x64 | V0.1 不发布 x86 / ARM64 版本 |
| Java 运行时 | 应用内置 JRE（`jlink` 裁剪的 Temurin 21 运行时），用户无需单独安装 Java | 基线 §11；jlink 失败时回退完整 JRE 并在文档记录 |
| 磁盘 | 构建占用 3–5 GB（含 Electron + JRE + 安装包）；安装后占用以 DEPLOYMENT.md 实测为准 | 基线 §1 |
| 内存 | 建议 8 GB 及以上；应用常驻内存目标见 §4.1 | 设计补充（目标值） |
| 显示 | 主窗口最小 1024×680，建议工作区 ≥1280×820（如 1440×900）；1280×800 需最大化/缩放适配；系统缩放 100%–200% | 基线 §5（窗口尺寸）；分辨率建议与缩放范围为设计补充 |
| 网络 | 本地功能（历史、设置、模型管理）离线可用；AI 问答需能访问所选供应商的 HTTPS 端点 | 基线 §7、§8 |
| 安装权限 | 按用户安装（`perMachine=false`），不要求管理员权限，允许修改安装目录 | 基线 §11 |
| 其他 | 系统需可用 Windows 凭据管理器；写入失败默认不保存，仅经用户明确确认后降级 DPAPI 并在设置页持续展示降级状态（基线 §9 第 2 条、ADR-019） |

> 设计补充：基线 §1 仅实测 Windows 11；Win10 21H2+、DPI 100%–200%、x64 为 V0.1 兼容性目标。**当前开发机实测环境为 Windows 11；Windows 10 的兼容性验证列入 TEST-PLAN 兼容性矩阵，在完成实测前不得宣称已在 Win10 验证通过。**

### 1.5 产品原则

1. **需求服从基线**：任何功能不得超出基线 §0 允许范围，不得引入 §0 禁止能力。
2. **本地优先、最小外发**：除用户主动发起的 AI 请求外，不向任何服务器发送数据；V0.1 不含遥测/统计上报。
3. **失败可见**：启动失败、供应商错误、流中断、迁移失败都必须以中文提示 + 错误码 + 可操作入口（重试/打开日志目录）呈现，不静默失败。
4. **可回退**：任何破坏性操作（删除会话、清空消息、删除供应商）需二次确认；卸载默认保留用户数据。
5. **不虚构完成度**：本文所有"验收标准"是待验证条件，不代表已开发/已测试完成；实际结果以 TEST-PLAN.md 执行记录与 Sprint 验收为准。

---

## 2. 使用场景与授权声明

### 2.1 授权前置声明（强制）

> **使用 Interview Copilot 前，用户须获得面试方 / 考试方的明确授权。**
>
> - 实时面试辅助场景：必须在面试开始前取得面试官/招聘方对"使用 AI 辅助工具"的明确同意（口头或书面均可，但用户须能自行举证）；未获授权不得使用。
> - 笔试/在线测评训练场景：仅可用于**已结束的**考试复盘、公开题库练习、或考试方明确允许使用 AI 的训练环境；不得用于正在进行的受限考试。
> - 产品本身无法验证授权真实性，也无法阻止用户隐瞒使用。因此**授权确认责任在用户**；产品通过"常显 AI 辅助标识、可见窗口、不做隐藏能力"来降低隐瞒使用的可能性。
> - 首次启动后，问答页展示一次可关闭的授权提示条（仅会话内 UI 状态，不新增持久化设置键）；"关于"页、安装包用户说明中同时展示完整授权与红线声明。

> 设计补充：基线 §0 要求"使用前须获得面试方/考试方明确授权"，但未定义提示位置；本节的提示条/关于页/用户说明为实现方式，不改变基线配置键集合（见 §3.9 边界）。

### 2.2 场景 S1：AI 模拟面试

| 项目 | 内容 |
|---|---|
| 场景描述 | 用户请求 AI 扮演面试官提问、追问、点评；或用户自拟问题请 AI 扮演候选人示范回答 |
| 前置条件 | 已配置至少一个可用供应商与模型；用户处于自主练习环境 |
| V0.1 产品行为 | 通过问答页选择内置提示词模板 `QA_DEFAULT`（面试问答教练，scene=QA）进行单轮/多轮对话；`MOCK_INTERVIEWER`（模拟面试官，scene=MOCK_INTERVIEW）已随 `V2__seed_providers_and_prompts.sql` 种子写入，但 V0.1 不提供模拟面试流程入口，仅供 V0.2 使用 |
| 产品不做 | 不做面试流程状态机、不做自动评分、不做音视频、不做实时语音转写（V0.2+ 评估） |
| 授权要求 | 自主练习无需额外授权；若练习涉及他人题目/内部题库，由用户自行确认使用权限 |

### 2.3 场景 S2：面试方明确允许时的实时辅助

| 项目 | 内容 |
|---|---|
| 场景描述 | 面试官明确允许候选人使用 AI 辅助（如允许查资料、允许 Copilot 类工具），或用于面试官一方允许的远程面试辅助记录 |
| 前置条件 | **面试方明确允许**（§2.1），且使用方式不违反面试方设定的任何限制（如禁止录屏、禁止共享屏幕等） |
| V0.1 产品行为 | 悬浮窗（520×420，可调 380×260–900×720、默认置顶、可调透明度 0.6–1.0）+ 全局快捷键 `CommandOrControl+Shift+Space` 呼出；主窗口/悬浮窗常显产品名与"AI 辅助"标识；用户可随时显示/隐藏 |
| 产品不做 | 不隐藏窗口、不隐藏进程、不伪装标题、不启用 `setContentProtection(true)`、不对抗屏幕录制/共享/监考软件 |
| 授权要求 | **必须获得面试方明确授权**；用户不得以任何方式向面试方隐瞒 AI 使用 |

### 2.4 场景 S3：AI 笔试训练

| 项目 | 内容 |
|---|---|
| 场景描述 | 用户用问答方式讲解算法/计算机基础题思路、复盘已结束的笔试、练习知识点 |
| 前置条件 | 已配置可用供应商；AI 输出仅作为学习参考 |
| V0.1 产品行为 | 通过问答页提问并流式获得讲解（Markdown + 代码高亮），支持追问、复制答案、历史回看；内置 `WRITTEN_TEST_TUTOR`（笔试训练，scene=WRITTEN_TEST）已种下但 V0.1 不启用专项流程 |
| 产品不做 | 不做题库管理、不计时、不判题、不抓取在线笔试页面、不做 OCR 识别题目（红线）；不用于正在进行的受限考试 |
| 授权要求 | 仅限已结束考试复盘或考试方允许的训练；**严禁用于代考** |

### 2.5 场景 S4：个人面试知识库

| 项目 | 内容 |
|---|---|
| 场景描述 | 用户把面试问答、项目复盘沉淀在本机历史会话中，形成个人可检索的面试知识沉淀 |
| 前置条件 | 本地数据目录可写；用户自行决定保存内容 |
| V0.1 产品行为 | 以本地 SQLite（`data/interview-copilot.db`）保存 `chat_session` / `chat_message`；支持搜索、置顶、归档、改名、删除、清空；数据仅在本机 |
| 产品不做 | 不做文档导入、向量检索/RAG、跨设备同步（`V3__knowledge_base.sql` 为 V0.3 规划，V0.1 不创建）；不上传任何内容 |
| 授权要求 | 用户须确保保存的内容不侵犯他人隐私/商业秘密；AI 请求内容会发送至用户所选供应商 |

### 2.6 产品红线（永久性，任何版本不得违反）

以下为**产品红线**，不是"V0.1 暂缓"而是**永久禁止**；任何需求、设计、实现、文档出现下列能力均视为阻断发布的严重缺陷：

| 红线 | 禁止内容 | 落地要求 |
|---|---|---|
| R-01 禁止隐瞒使用 | 隐藏 AI 使用痕迹、伪装人类作答、欺骗考官 | 窗口常显产品名与"AI 辅助"标识；不提供"隐身模式"；文档/UI 明确 AI 参与 |
| R-02 禁止规避监考 | 规避监考、绕过考试检测、对抗屏幕录制/监考软件 | 不实现 `setContentProtection(true)`；不检测/反制录屏软件；不做窗口隐藏注入 |
| R-03 禁止窃取输入 | 隐蔽后台截屏、OCR 窃取题目、注入其他进程、模拟键鼠代替用户操作 | 不申请屏幕采集权限；不调用截屏/OCR；不做 `SendInput`/进程注入；不读取其他应用内容 |
| R-04 禁止阅后即焚 | 任何"阅后即焚""对考官隐藏""自动擦除使用记录"类功能 | 不做自动删除使用痕迹；本地历史由用户显式管理 |
| R-05 禁止伪装身份 | 隐藏进程、伪装窗口标题/图标、冒充其他应用 | 桌面/开始菜单快捷方式与窗口标题使用产品名；进程名不伪装 |
| R-06 禁止未授权作弊 | 将产品用于未获授权的实时面试/考试作弊 | 授权声明前置（§2.1）；不提供任何协助隐瞒的能力 |

红线在 SECURITY.md、ELECTRON.md、ARCHITECTURE.md 中同样必须出现；PRD 与实现冲突时以红线为准。

### 2.7 用户责任与使用边界

1. 用户须自行确认使用场景合法、合规、获授权，并遵守所在地区法律与面试方/考试方规则。
2. AI 输出可能不准确、不完整或过时，用户须自行判断，不得将 AI 输出直接作为事实依据。
3. 用户不得将产品用于生成虚假履历、代考、冒充他人、侵犯他人隐私或商业秘密。
4. 因未获授权或违规使用产生的后果由用户自行承担；产品设计上不提供任何规避追责的能力。
5. 产品不提供、不承诺任何"通过面试/通过考试"的结果。

### 2.8 场景与需求映射

| 场景 | 主要需求 | 版本 |
|---|---|---|
| S1 AI 模拟面试 | FR-011、FR-012、FR-016、FR-015（V0.2 增加模拟面试流程） | V0.1 问答形态 / V0.2 流程化 |
| S2 明确授权下的实时辅助 | FR-013、FR-014、FR-012、FR-017 | V0.1 |
| S3 AI 笔试训练 | FR-011、FR-012、FR-016、FR-015 | V0.1 问答形态 / V0.3 专项 |
| S4 个人面试知识库 | FR-005、FR-015（V0.3 增加 RAG 知识库） | V0.1 本地沉淀 / V0.3 RAG |
| 全部场景 | FR-001–FR-004、FR-006–FR-010、FR-018 | V0.1 基础平台 |

---

## 3. 功能需求

### 3.0 需求编号与验收约定

- V0.1 全部能力归并为 **18 项功能需求**，编号 **FR-001–FR-018**，逐项与基线 §3/§4/§5/§6/§7/§8/§9/§10/§11 对应。
- 每项需求包含：描述、用户故事、交互流程、边界、验收标准、优先级，并标注所属 Sprint 与基线依据。
- 验收标准为**可测试、可观察**的条件；具体测试用例 ID（UT/IT/E2E-xxx）与覆盖率门槛由 [`TEST-PLAN.md`](./TEST-PLAN.md) 定义。
- 通用验收前置：在基线 §1 实测环境（Windows 11 10.0.26300、Node.js 24.18.0、JDK Temurin 21.0.12.1、Maven 3.10.0）或经 Lead 批准的等价环境执行；需要"可用供应商"的用例使用真实 Key 或 TEST-PLAN 定义的模拟上游。
- 支撑性能力（系统托盘、主题、统一错误提示、空态/加载态、日志查看入口）不单独编号，分别并入 FR-002、FR-003、FR-014 的验收范围。

> 设计补充：基线未定义优先级语义，本文约定：**P0** = V0.1 发布阻断项，缺失即不得发布；**P1** = V0.1 计划交付项，正常排期完成，若 Sprint 3 期末出现进度风险，须由 Lead 在 Sprint 4 评审中书面决定其范围削减或延后，并在 CHANGELOG.md 与发布说明中登记，不得静默删除。

#### 需求总览

| 编号 | 能力 | 优先级 | 所属 Sprint | 一句话验收 |
|---|---|---|---|---|
| FR-001 | Monorepo 工程与构建骨架 | P0 | Sprint 0（TASK-001–004） | `npm ci` 后根脚本可执行，目录/锁版符合基线 §3 |
| FR-002 | 主窗口与单实例 | P0 | Sprint 0（TASK-009） | 1280×820 主窗口按基线 §4 顺序出现，几何持久化 |
| FR-003 | 页面结构与路由 | P0 | Sprint 0（TASK-010） | `/` `/history` `/providers` `/settings` `/about` `/floating` 可达 |
| FR-004 | 本地 HTTP 服务 | P0 | Sprint 0（TASK-005/006/008） | 仅 127.0.0.1，令牌鉴权，统一响应与错误码 |
| FR-005 | SQLite 本地存储 | P0 | Sprint 0（TASK-007） | 7 张 V0.1 表可用，重启数据不丢 |
| FR-006 | Flyway 数据库迁移 | P0 | Sprint 0（TASK-007） | V1/V2 首次执行、二次跳过、失败拒启 |
| FR-007 | 自动启动/托管 Java 服务 | P0 | Sprint 0（TASK-011） | 健康检查就绪、崩溃重启、退出无残留 |
| FR-008 | AI Provider Adapter | P0 | Sprint 1（TASK-015–028） | 三种协议流式归一化、重试/取消符合 §8 |
| FR-009 | 多供应商/多模型配置管理 | P0 | Sprint 1（TASK-015–028）+ Sprint 3 UI | 5 个内置供应商、CRUD、测试、同步、默认模型 |
| FR-010 | Windows 安全密钥管理 | P0 | Sprint 1（TASK-015–028） | Key 仅存 CredMan（或经用户确认后的 DPAPI），全链路无明文 |
| FR-011 | AI 问答 | P0 | Sprint 1 + Sprint 2（TASK-029–042） | 提问→会话→消息→错误映射闭环 |
| FR-012 | SSE 流式回答 | P0 | Sprint 1 + Sprint 2（TASK-029–042） | 6 类事件、取消、错误、部分内容保留 |
| FR-013 | 悬浮窗 | P1 | Sprint 3（TASK-043–056） | 置顶/拖拽/透明度/隐藏，无幽灵模式 |
| FR-014 | 全局快捷键 | P1 | Sprint 3（TASK-043–056） | 默认两键可用、可改、冲突可见 |
| FR-015 | 历史会话 | P0 | Sprint 2（TASK-029–042） | 搜索/置顶/归档/删除/清空持久化 |
| FR-016 | Markdown 渲染 | P0 | Sprint 2（TASK-029–042） | 高亮 + 清洗，无 XSS、无远程图片 |
| FR-017 | 复制答案 | P1 | Sprint 2（TASK-029–042） | 主通道 + 降级通道均可用并有反馈 |
| FR-018 | Windows 安装包 | P0 | Sprint 0 骨架（TASK-012）+ Sprint 4（TASK-057–064） | NSIS 安装/卸载冒烟全通过，数据保留 |

### 3.1 FR-001 Monorepo 工程与构建骨架

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 0，TASK-001–TASK-004 |
| 基线依据 | §2、§3、§11；ADR-001、ADR-002、ADR-003、ADR-016 |

**描述**：建立单一 Git 仓库（根目录 = `C:\Users\Lenovo\Desktop\ms`）的 Monorepo：根 `package.json` 为私有包，`workspaces: ["apps/*", "packages/*"]`；`apps/desktop` 为 Electron + Vue 3 桌面端（包名 `@interview-copilot/desktop`），`apps/server` 为 Spring Boot 服务端（groupId `com.interviewcopilot`，artifactId `interview-copilot-server`，主类 `com.interviewcopilot.InterviewCopilotApplication`），`packages/shared` 为 `@interview-copilot/shared`（IPC 契约、API DTO 类型、常量）；`scripts/` 放 PowerShell 脚本；`dist/` 构建产物 gitignore。依赖全部精确版本并提交 `package-lock.json`，后端提交 Maven Wrapper（`mvnw`/`mvnw.cmd`，3.10.0）。根脚本至少包含 `check:env`、`dev`、`build`、`build:server`、`build:jre`、`build:installer`、`test`、`test:server`、`test:desktop`、`lint`、`verify`。

**用户故事**：作为开发者，我希望 clone 仓库后按 README/DEVELOPMENT.md 执行少量命令即可完成环境检查、开发启动与构建，以便团队并行开发且构建可复现。

**交互流程**：
1. `git clone` 仓库（首次 `git init` 于 TASK-001 执行；当前仓库除 `docs/` 外为空）。
2. `npm ci` 安装根与 workspace 依赖（Node.js 24.18.0 / npm 11.16.0）。
3. `npm run check:env` 检查 Node、npm、JDK 21、Maven、Git、磁盘与网络，输出逐项通过/失败及修复建议（`scripts/check-env.ps1`）。
4. `npm run dev` 先构建服务端 jar，再启动 electron-vite 开发模式（见 FR-007）。
5. `npm run verify` 串行执行 lint、前后端测试与构建校验；失败以非 0 退出码结束。
6. 发布构建按 `build:server` → `build:jre` → `build:installer` 顺序执行。

**边界**：
- 不使用 pnpm，改用 npm workspaces（ADR-001）；不引入需本地编译的 Node 原生模块（本机无 VS Build Tools/Windows SDK）；electron-vite 的 `@swc/core` 为 optional peer，V0.1 不安装。
- TypeScript 锁 5.9.3（ADR-002），Tailwind CSS 锁 3.4.19（ADR-003），ESLint 锁 9.39.5（ADR-016），不得擅自升级。
- `dist/`、`node_modules/`、`target/`、`build/` 等构建产物不入库；`package-lock.json` 必须提交。
- 版本号 `0.1.0` 三处一致（根 `package.json`、`apps/desktop/package.json`、`apps/server/pom.xml`）。
- 仓库初始化、工程规范、依赖锁定分别由 TASK-001/TASK-002/TASK-003 完成；本文不虚构这些任务已完成。

**验收标准**：
- [ ] `npm ci` 在干净环境成功；`npm run check:env` 对缺失项给出明确失败原因与非 0 退出码。
- [ ] 目录结构、包名、groupId/artifactId/主类与基线 §3 完全一致。
- [ ] 根脚本 `check:env`、`dev`、`build`、`build:server`、`build:jre`、`build:installer`、`test`、`test:server`、`test:desktop`、`lint`、`verify` 均存在且可执行到预期阶段。
- [ ] `npm run lint` 与 TypeScript 类型检查（含 `vue-tsc`）以 0 error 结束。
- [ ] `package-lock.json` 已提交且 `npm ci` 可复现；无未锁定的直接依赖。
- [ ] 前后端测试命令可被根脚本调用并输出报告（通过/失败数量）。

### 3.2 FR-002 主窗口与单实例

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 0（TASK-009）；Sprint 2/3 细化交互 |
| 基线依据 | §4、§5 |

**描述**：Electron 主进程创建主窗口：1280×820（最小 1024×680），`frameless` 自绘标题栏（自绘最小化/最大化/关闭按钮，标题显示产品名 "Interview Copilot" 与"AI 辅助"标识）。启动期显示本地启动画面，不加载任何远程内容；后端就绪后创建并展示主窗口并加载 hash 路由 `/`。应用持有单实例锁，重复启动时聚焦已有主窗口。窗口尺寸、位置、最大化状态持久化到 `%APPDATA%\InterviewCopilot\window-state.json`（开发为 `%APPDATA%\InterviewCopilot-dev`）。

**用户故事**：作为用户，我希望双击快捷方式后看到一个融合产品风格的稳定窗口，并且重复双击不会开出第二个实例、窗口大小/位置被记住，以便快速开始使用。

**交互流程**：
1. 用户双击桌面/开始菜单快捷方式。
2. 主进程获取单实例锁；若已有实例，则唤醒并聚焦已有主窗口，新进程退出。
3. 解析数据目录 → 选端口 → 生成令牌 → spawn Java → 轮询健康检查（详见 FR-007）；此期间显示本地启动画面。
4. `GET /api/v1/health` 就绪后创建主窗口，恢复 `window-state.json` 中的几何信息，加载 `/`。
5. 用户可拖动标题栏、最小化、最大化/还原、关闭；移动/缩放/最大化变化在合理节流后写回 `window-state.json`。
6. 关闭主窗口默认退出应用并执行完整退出顺序（见 FR-007）；托盘菜单提供"显示主窗口 / 显示悬浮窗 / 退出"。

**边界**：
- 单实例锁在创建窗口前获取；不做多主窗口、不做多用户。
- 主窗口使用 `frameless`，但自绘按钮必须可用、可键盘聚焦；不做自定义标题栏外的系统菜单隐藏技巧。
- 不启用 `setContentProtection`（红线 R-02）；窗口标题不得伪装成其他应用（R-05）。
- 启动期不加载远程页面；启动画面为本地产物。
- 主窗口关闭行为补充定义（基线未明确）：默认"关闭即退出整个应用"，避免后台残留进程与用户困惑；托盘菜单保留显式"退出"。

> 设计补充：基线未定义主窗口关闭按钮语义与托盘菜单项；本文约定关闭主窗口 = 退出应用（触发 `before-quit` 流程），托盘菜单为"显示主窗口 / 显示悬浮窗 / 退出"，不实现"关闭到托盘"。此约定不改变基线 §4 的生命周期，只消除交互歧义。

**验收标准**：
- [ ] 主窗口初始尺寸 1280×820、最小 1024×680，`frameless` 自绘标题栏三个按钮均可用。
- [ ] 标题栏常显产品名与"AI 辅助"标识，不可通过设置隐藏。
- [ ] 连续启动两次只存在一个应用实例，第二次启动聚焦已存在主窗口。
- [ ] 修改窗口大小/位置/最大化后退出并重启，几何信息从 `window-state.json` 正确恢复。
- [ ] 拖拽/最小化/最大化/关闭操作无异常；关闭后进程退出（见 FR-007 验收）。
- [ ] 代码中不存在 `setContentProtection(true)` 调用（静态检查 + 运行时校验）。
- [ ] 启动画面为本地产物，不发起任何远程页面加载（DevTools Network 校验）。

### 3.3 FR-003 页面结构与路由

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 0（TASK-010） |
| 基线依据 | §5、§10 |

**描述**：渲染进程采用 Vue 3 `<script setup>` + TypeScript + Pinia + vue-router（**hash 模式**）+ Element Plus（按需自动导入）+ Tailwind CSS（`preflight:false`）。页面与路由：`/`（问答，`ChatView`）、`/history`（历史，`HistoryView`）、`/providers`（供应商与模型，`ProvidersView`）、`/settings`（设置，`SettingsView`）、`/about`（关于，`AboutView`）、`/floating`（悬浮窗专用，`FloatingView`）。布局：`MainLayout`（主窗口侧边导航 + 内容区）、`FloatingLayout`（悬浮窗紧凑布局）。状态：`stores/{session.ts,provider.ts,settings.ts,ui.ts}`；服务层 `services/{http.ts,sse-parser.ts,chat-api.ts,provider-api.ts,settings-api.ts}`；组合式函数 `composables/{useSseChat.ts,useMarkdown.ts,useAutoScroll.ts}`。

**用户故事**：作为用户，我希望在"问答 / 历史 / 供应商 / 设置 / 关于"之间稳定切换，刷新或重启后不迷路，且界面风格统一，以便专注面试准备。

**交互流程**：
1. 主窗口加载后进入 `/`（问答页），左侧导航高亮当前项。
2. 点击导航项切换到对应页面；浏览器式前进/后退不适用（桌面应用），但路由变化不产生整页闪烁。
3. 各页面具备加载态、空态（无供应商/无会话/无历史）、错误态（接口失败显示错误码 + 重试）。
4. 未配置可用供应商时，`/` 页展示引导入口"去配置供应商"跳转 `/providers`。
5. 悬浮窗加载 `/floating`，使用 `FloatingLayout`，不显示主导航。

**边界**：
- 必须使用 hash 路由（生产以 `file://` 加载，history 模式会 404）。
- 不加载任何远程页面/远程脚本；不内嵌 webview（`webviewTag:false`）。
- 不做登录页/账号页（V0.1 无账号体系）；不做多语言 UI（`app.language=zh-CN`）。
- 视觉层：Element Plus 与 Tailwind 共存，`preflight:false` + 自写 reset，不得出现全局样式冲突导致按钮/表单错位。
- 路由守卫不做权限校验（本地单用户），但需处理非法路由重定向到 `/`。

**验收标准**：
- [ ] `/`、`/history`、`/providers`、`/settings`、`/about`、`/floating` 六个路由可达且渲染正确布局。
- [ ] 非法 hash 路由重定向到 `/`，不出现空白页。
- [ ] 每个页面具备加载态/空态/错误态，错误态展示中文提示 + 错误码 + 重试入口。
- [ ] 未配置供应商时问答页出现"去配置供应商"引导并可跳转。
- [ ] 主导航高亮与当前路由一致；悬浮窗不渲染主导航。
- [ ] 生产构建产物中无远程 URL 引用（CSP 校验不出现远程脚本源）。

### 3.4 FR-004 本地 HTTP 服务

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 0（TASK-005/TASK-006/TASK-008） |
| 基线依据 | §4、§7、§9 |

**描述**：Spring Boot 3.5.16 + Java 21 应用仅监听 `server.address=127.0.0.1`，默认端口 **18765**；被占用时由 Electron 依次尝试 **18766–18774**（最多 10 次）并通过环境变量 `ICP_PORT` 传入。API Base 为 `http://127.0.0.1:<port>/api/v1`，JSON UTF-8，时间为 ISO-8601 UTC。除 `GET /health` 外所有 `/api/**` 必须携带请求头 `X-ICP-Token`（32 字节随机令牌，每启动轮换，常量时间比较），失败返回 401 `SECURITY_UNAUTHORIZED`。非 SSE 响应统一封装：成功 `{"success":true,"data":<T>,"traceId":"<uuid>"}`，失败 `{"success":false,"error":{"code":"...","message":"...","details":{}},"traceId":"<uuid>"}`；分页参数 `page`（1 起）/`size`（默认 20，最大 100），响应 `data={items,total,page,size}`。CORS 仅允许 `http://localhost:5173`（dev）与 `Origin: null`（file:// prod）。

**用户故事**：作为桌面端开发者，我希望前后端之间有一个稳定、可鉴权、错误可追溯的本地接口层，以便前端无需关心后端实现细节，安全上也不把接口暴露给本机之外的进程。

**交互流程**：
1. 主进程选定端口后 spawn Java，注入 `ICP_PORT`、`ICP_LOCAL_TOKEN` 等环境变量（见 FR-007）。
2. Java 启动完成后监听 `127.0.0.1:<port>`，注册安全过滤器。
3. 前端 `services/http.ts` 从 preload 获取 `apiBase` 与 `token`，为每个请求附加 `X-ICP-Token`。
4. 后端处理请求：参数校验 → 业务逻辑 → 统一响应封装（含 `traceId`）。
5. 异常由 `GlobalExceptionHandler` 转换为稳定错误码；上游异常脱敏后返回，不透传供应商原始报文。
6. 前端将错误码映射为中文提示（`shared` 常量表），展示"供应商/错误码/重试"三要素。

**边界**：
- 不监听 `0.0.0.0`；不提供公网访问；不引入 Spring Security 完整框架（用自定义 `LocalTokenFilter`）。
- 不引入 springdoc/Swagger UI（接口文档以 API.md 为准）。
- 不做账号/登录/多用户；无 CSRF token（本地无浏览器 cookie 会话，靠自定义头 + Origin 校验）。
- 错误码为稳定枚举，禁止随意新增；新增须先在基线 §7.4 登记并同步 API.md/TEST-PLAN.md。
- 时间统一 ISO-8601 UTC（如 `2026-11-30T01:02:03.456Z`）。

**验收标准**：
- [ ] 服务仅绑定 `127.0.0.1`，`netstat`/资源监视器可见非 `0.0.0.0` 监听；本机其他网卡地址不可访问。
- [ ] 无令牌或错误令牌访问 `/api/v1/settings` 返回 401 与错误码 `SECURITY_UNAUTHORIZED`；`GET /api/v1/health` 无需令牌。
- [ ] 成功响应含 `success/data/traceId`，失败响应含 `success/error.code/error.message/traceId`。
- [ ] 分页响应的 `page/size/total/items` 符合约定；`size` 超过 100 时被限制为 100。
- [ ] 非 SSE 响应 `Content-Type` 为 UTF-8 JSON；错误 `message` 不包含 API Key、`Bearer ...` 明文。
- [ ] CORS 仅放行 `http://localhost:5173` 与 `Origin: null`，其他 Origin 被拒绝。

### 3.5 FR-005 SQLite 本地存储

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 0（TASK-007） |
| 基线依据 | §6、ADR-009、ADR-012、ADR-014 |

**描述**：本地数据目录生产为 `%APPDATA%\InterviewCopilot`、开发为 `%APPDATA%\InterviewCopilot-dev`；数据库文件为 `data/interview-copilot.db`。V0.1 使用 7 张表：`app_setting`、`ai_provider`、`ai_model`、`prompt_template`、`chat_session`、`chat_message`、`ai_call_log`。主键统一 `INTEGER PRIMARY KEY AUTOINCREMENT`；时间 TEXT ISO-8601 UTC（DDL 默认 `strftime('%Y-%m-%dT%H:%M:%fZ','now')`）；布尔 INTEGER 0/1；JSON 字段 TEXT。SQLite 采用 `journal_mode=WAL`、`busy_timeout=5000`、`synchronous=NORMAL`、`PRAGMA foreign_keys=ON`；Hikari 连接池 `maximum-pool-size=1`（SQLite 单写者）。索引：`idx_chat_session_last(last_message_at DESC, archived)`、`idx_chat_message_session(session_id, seq)`、`idx_ai_model_provider(provider_id)`、`idx_ai_call_log_created(created_at)`。

**用户故事**：作为用户，我希望关闭应用再打开后会话、设置、模型配置仍然在，并且删除会话时其消息一并清理干净，以便把本地数据当作可信的个人知识沉淀。

**交互流程**：
1. Java 启动时按 `ICP_DATA_DIR` 解析数据目录，确保 `data/` 存在。
2. JDBC 连接串启用 `foreign_keys=ON` 与外键级联；Hikari 池大小 1。
3. 读写通过 MyBatis Mapper 完成（Controller 不直接写 SQL）；写操作短事务。
4. 删除会话级联删除 `chat_message`；清空消息使 `chat_session.message_count` 归零并更新 `updated_at`。
5. 数据库忙时返回 503 `COMMON_DB_BUSY`（前端提示重试），不得静默吞错。
6. `ai_call_log` 只记录调用元数据（`request_id`、供应商/模型、状态、HTTP 状态、错误码、tokens、latency），**不记录提示词/回答内容**。

**边界**：
- 单机单用户，不做多进程共享数据库；不支持多实例同时读写。
- 不做数据库内可视化/导出 UI；备份/迁移说明以 DEPLOYMENT.md 为准（WAL 模式需同时处理 `-wal`/`-shm` 文件）。
- V0.1 不创建 `V3__knowledge_base.sql` / `V4__mock_interview.sql` 对应实体（规划中，见本文 §6.4、§6.5）。
- 表名/列名/索引名必须与 DATABASE.md 完全一致，不得自行增删列。
- 已提交事务在进程崩溃后不丢（WAL）；断电场景受 `synchronous=NORMAL` 约束，需在文档说明（ADR-014）。

**验收标准**：
- [ ] 首次启动后 7 张表与 DATABASE.md 定义的字段、类型、约束、索引一致（结构对比通过）。
- [ ] 数据库以 WAL 模式运行（存在 `-wal`/`-shm` 文件）；连接池最大连接数为 1。
- [ ] 新建会话/消息后重启应用，数据仍可读取；`created_at`/`updated_at` 为 ISO-8601 UTC。
- [ ] 删除会话后其消息被级联删除；清空消息后消息数为 0 且会话仍在。
- [ ] 并发写入触发忙时返回 `COMMON_DB_BUSY`（503）而非 500 或进程崩溃。
- [ ] `ai_call_log` 中不存在提示词/回答正文（字段层面无内容列，实测检查）。
- [ ] `PRAGMA foreign_keys` 为 ON；`app_setting` 中默认设置项键值符合本文 §3.9 默认设置项表（基线 §6.2）。

### 3.6 FR-006 Flyway 数据库迁移

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 0（TASK-007） |
| 基线依据 | §6.3、ADR-004 |

**描述**：使用 Flyway（Boot 托管的 11.7.2，`flyway-core` 已内置 SQLite 支持，不覆盖版本）管理数据库版本。配置：`locations=classpath:db/migration`、`baseline-on-migrate=false`、`validate-on-migrate=true`、`clean-disabled=true`、`out-of-order=false`。已应用迁移：`V1__init_schema.sql`（7 张表 + 索引）、`V2__seed_providers_and_prompts.sql`（5 个内置供应商、3 个内置提示词、默认设置项）。启动时先完成迁移再对外提供接口；迁移失败以 `DB_MIGRATION_FAILED` 记录并**拒绝启动**，日志落盘。

**用户故事**：作为用户，我希望应用升级后数据库结构与种子数据自动、可校验地更新，且升级失败时应用明确报错而不是带着坏数据继续运行。

**交互流程**：
1. Java 启动 → 数据源初始化 → Flyway 扫描 `classpath:db/migration`。
2. 校验已应用迁移与本地脚本的 checksum；不匹配则启动失败。
3. 按版本顺序执行未应用迁移（V1、V2）。
4. 种子数据写入：内置供应商 `is_builtin=1`（`credential_ref`/`key_hint` 为空，用户配置后写入）；内置提示词 `QA_DEFAULT`（QA）、`MOCK_INTERVIEWER`（MOCK_INTERVIEW）、`WRITTEN_TEST_TUTOR`（WRITTEN_TEST）；默认 `app_setting` 键值见本文 §3.9 默认设置项表。
5. 迁移完成后启动 Web 服务；`/api/v1/health` 返回 `db:'UP'`。
6. 失败时记录 `DB_MIGRATION_FAILED` 与服务端日志，主进程健康检查超时后按 FR-007 提示并允许打开日志目录。

**边界**：
- 不启用 `clean`（`clean-disabled=true`）；不允许 `baseline-on-migrate`；不允许乱序迁移。
- 已应用迁移文件不得修改（修改即 checksum 不匹配）；结构变更一律新增版本。
- SQLite 不支持大量 `ALTER TABLE`，未来变更新增表/重建表（建新表→复制→删旧表→改名）并在迁移注释说明。
- V3/V4 仅"规划中"，V0.1 不得创建；不得在迁移中写入真实 API Key。

**验收标准**：
- [ ] 空数据库首次启动后 `flyway_schema_history` 含 V1、V2 两条成功记录，7 张业务表与索引齐全。
- [ ] 二次启动不再执行 V1/V2（记录数不变、无重复种子数据）。
- [ ] 5 个内置供应商 `code/name/protocol/base_url` 与 §3.9 表格逐字一致；3 个内置提示词 `code/scene` 正确。
- [ ] 篡改已应用迁移文件的 checksum 后启动失败，错误码 `DB_MIGRATION_FAILED`，服务未对外提供接口。
- [ ] 迁移失败日志写入 `logs/server.log`（或 `ICP_LOG_DIR` 指定目录），主进程可"打开日志目录"。
- [ ] `clean` 不可用；V0.1 数据库中不存在 `knowledge_document`、`knowledge_chunk`、`mock_interview` 等规划表。

### 3.7 FR-007 自动启动与托管 Java 服务

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 0（TASK-011） |
| 基线依据 | §4、§3.1、§9、ADR-010、ADR-017 |

**描述**：Electron 主进程负责 Java 服务全生命周期：生成 32 字节令牌（`crypto.randomBytes(32).toString('hex')`）、选择端口、注入环境变量、spawn `java.exe -jar app.jar`、轮询健康检查、优雅关闭、崩溃恢复。注入环境变量：`ICP_DATA_DIR`（必填）、`ICP_PORT`（必填）、`ICP_LOCAL_TOKEN`（必填）、`ICP_LOG_DIR`（可选）、`ICP_ENV`=`prod|dev`；开发/测试可用 `ICP_JAVA_BIN` 覆盖 java 路径。启动顺序：单实例锁 → 解析数据目录 → 选端口 → 生成令牌 → spawn Java → 轮询 `GET /api/v1/health`（间隔 250 ms，超时 45 s）→ 就绪后创建主窗口 → 注册快捷键 → 托盘。退出顺序：拦截 `before-quit` → `POST /api/v1/admin/shutdown`（带令牌）→ 等待进程退出 ≤5 s → 超时执行 `taskkill /PID <pid> /T /F` → 释放端口/快捷键。崩溃恢复：Java 异常退出时弹窗提示并最多自动重启 3 次（指数退避 2 s/5 s/10 s），仍失败提供"打开日志目录"。后端进程每次重启（含崩溃恢复）都重新探测端口并生成新令牌；主进程在健康检查通过后广播 `READY`，前端收到后重新调用 `icp:backend:get-endpoint` 刷新 `apiBase/token`（ADR-017）。

**用户故事**：作为用户，我希望双击应用后不需要手动启动任何服务，Java 后台进程自动就绪；应用退出后后台进程不残留；服务偶发崩溃时能自动恢复，以便把应用当作一个普通 Windows 软件使用。

**交互流程**：
1. 主进程应用启动 → 单实例锁 → 解析 `%APPDATA%\InterviewCopilot`（dev 为 `%APPDATA%\InterviewCopilot-dev`）。
2. 从 18765 开始探测端口，占用则依序尝试 18766–18774（最多 10 次），全部失败则显示启动失败并退出。
3. 生成令牌并 spawn 内置 `java.exe`（dev 模式使用系统 java + 本地 jar，同一代码路径）。
4. 每 250 ms 请求 `GET /api/v1/health`，45 s 内就绪则创建主窗口；超时则显示失败、提供"打开日志目录"与重试。
5. 运行期间监听子进程退出事件；非正常退出按 2 s/5 s/10 s 退避重启，最多 3 次，重启期间主窗口显示"服务重启中"状态（通过 `icp:event:backend-status` 推送）。每次重启（含崩溃恢复）重新探测端口并生成新令牌；再次健康检查通过后广播 `READY`，前端收到后重新调用 `icp:backend:get-endpoint` 刷新 `apiBase/token`（ADR-017）。
6. 用户退出时调用 `POST /api/v1/admin/shutdown`；等待 ≤5 s，超时强制 `taskkill`；确保无残留 java 进程后退出。

**边界**：
- 不安装 Windows 服务、不写注册表自启项；不加持系统级常驻。
- 不接管用户手动启动的同名服务；端口冲突按回退策略处理。
- 健康检查 45 s 为硬超时（基线 §4），不得改为无限等待。
- 启动/退出全链路日志落盘：`logs/main.log`、`logs/server.log`（或 `ICP_LOG_DIR`）。
- 崩溃重启不得导致数据库迁移重复执行/数据损坏（依赖 Flyway/幂等）。
- 生产环境 java 路径来自内置 JRE（jlink 裁剪）；jlink 失败时回退完整 JRE 并在文档记录（ADR-010）。

**验收标准**：
- [ ] 正常启动：主窗口出现前健康检查已返回 `UP`；`ICP_DATA_DIR`/`ICP_PORT`/`ICP_LOCAL_TOKEN` 被正确传入子进程（子进程环境校验）。
- [ ] 18765 被占用时自动使用 18766（或后续端口）；全部占用时给出明确失败提示。
- [ ] 健康检查间隔 250 ms、超时 45 s；超时后展示启动失败与"打开日志目录"入口。
- [ ] 手动结束 java 进程后自动重启且最多 3 次，退避为 2 s/5 s/10 s；3 次失败后提示并停止重试。
- [ ] 正常退出后 `tasklist` 无残留 java 进程、无残留端口占用；任务管理器无孤儿进程。
- [ ] 强杀主进程（模拟崩溃）后重新启动应用可正常恢复，数据库无损坏、迁移不重复执行。
- [ ] `logs/main.log` 与 `logs/server.log` 存在且包含启动/退出关键事件。
- [ ] 崩溃重启后端口与令牌已轮换：主进程广播 `READY` 后前端重新调用 `icp:backend:get-endpoint` 获取新 `apiBase/token`，旧令牌请求返回 401（ADR-017）。

### 3.8 FR-008 AI Provider Adapter

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 1（TASK-015–TASK-028） |
| 基线依据 | §8、ADR-008 |

**描述**：以统一接口 `AiProtocolAdapter` 适配三种供应商协议，将流式响应归一化为内部事件：`TextDelta`、`ReasoningDelta`、`Usage(prompt,completion,estimated)`、`Completed(finishReason)`；异常统一为 `AiProviderException(errorCode, retryable, upstreamStatus)`。接口方法：`protocol()`、`streamChat(cfg, req, sink, ct)`、`testConnection(cfg)`、`listModels(cfg)`。三种协议：

| protocol | 实现 | 端点 | 鉴权 | 解析要点 |
|---|---|---|---|---|
| `OPENAI_COMPATIBLE` | OpenAiCompatibleAdapter（OpenAI/DeepSeek/自定义共用） | `POST {baseUrl}/chat/completions` | `Authorization: Bearer` | `data:` 行、`[DONE]`、`choices[0].delta.content` / `delta.reasoning_content`、末尾 `usage`（请求带 `stream_options.include_usage=true`，不支持则忽略） |
| `ANTHROPIC` | AnthropicAdapter | `POST {baseUrl}/v1/messages` | `x-api-key` + `anthropic-version: 2023-06-01` | `message_start` / `content_block_delta`（`text_delta`、`thinking_delta`）/ `message_delta.usage.output_tokens` / `message_stop` |
| `GEMINI` | GeminiAdapter | `POST {baseUrl}/models/{model}:streamGenerateContent?alt=sse` | `x-goog-api-key` | `candidates[0].content.parts[].text`、`usageMetadata`、结束 `finishReason` |

超时：连接 10 s、首包 30 s、流空闲 60 s、整体上限 300 s（均可在 `AppProperties` 调整）。重试：仅在**尚未产生任何 delta** 且错误可重试（连接失败/超时/429/5xx）时重试 ≤2 次（退避 500 ms、1500 ms + 抖动）；流中断不自动重试；429 尊重 `Retry-After`（上限 10 s）。取消：`requestId → CancellationToken` 注册表，取消关闭底层流。用量：供应商返回则记录，否则按 `ceil(字符数/4)` 估算并置 `usage_estimated=1`。上下文装配：`systemPrompt(会话覆盖 > 模板 > 默认)` + 最近 `chat.contextMessageLimit`（默认 20）条 `COMPLETED` 消息 + 当前问题；按字符预算 `model.context_window * 3` 截断最旧消息并记录日志，不静默超限。

**用户故事**：作为用户，我希望无论使用 OpenAI、DeepSeek、Anthropic 还是 Gemini，提问体验（流式、错误提示、取消）保持一致；作为开发者，我希望新增供应商时只新增适配器而不用改业务层。

**交互流程**：
1. 服务端收到问答请求，校验 `providerId`+`modelKey` 已启用且有可用凭据（否则 `AI_PROVIDER_DISABLED` / `CONFIG_KEY_UNAVAILABLE`）。
2. 由 `ProviderService` 组装 `ProviderRuntimeConfig`（供应商行 + 解密后 Key + 模型参数）。
3. `AiStreamService` 选择 `AiProtocolAdapter`，装配 systemPrompt 与上下文，发起流式请求。
4. 适配器解析上游协议，回调 `AiStreamEvent`；服务端转换为 SSE 事件（见 FR-012）。
5. 结束后记录 `ai_call_log`（用量/延迟/状态/错误码），不记录内容。
6. 出错时按上游状态映射稳定错误码；在未产生 delta 前的可重试错误按策略重试。

**边界**：
- 不引入 tokenizer 依赖（用量估算即可）；不引入 WebFlux/响应式栈（ADR-008）；仅三种协议，其他协议不支持。
- 不把 API Key 写入日志/异常 message/数据库；上游原始报文不得直接透传用户（脱敏）。
- 不支持图片/文件/语音输入（V0.1 仅文本）；不支持工具调用/函数调用。
- 上游 4xx/5xx 由适配器映射为 §7.4 错误码；未知情况归 `AI_PROVIDER_BAD_RESPONSE`，禁止新增未登记错误码。
- 测试用 JDK 自带 `com.sun.net.httpserver.HttpServer` 模拟供应商，不引入 mockwebserver。

**验收标准**：
- [ ] 三种 protocol 在模拟上游下均可流式产出 `TextDelta`，Anthropic/Gemini 的 reasoning/usage 字段在存在时被正确解析。
- [ ] 统一事件顺序符合协议语义；结束事件携带 `finishReason`（`stop|length|cancelled|error`）。
- [ ] 上游 401/403 → `AI_PROVIDER_AUTH_FAILED`；429 → `AI_PROVIDER_RATE_LIMITED`；连接失败/DNS → `AI_PROVIDER_CONNECT_FAILED`；超时 → `AI_PROVIDER_TIMEOUT`；无法解析 → `AI_PROVIDER_BAD_RESPONSE`；上下文超限 → `AI_PROVIDER_CONTEXT_TOO_LONG`。
- [ ] 重试仅发生在"未产生 delta"的可重试错误，≤2 次且退避 500 ms/1500 ms + 抖动；已产生 delta 后中断不重试（`AI_STREAM_INTERRUPTED`）。
- [ ] 取消请求后底层流关闭，消息状态 `CANCELLED`，保留已生成内容。
- [ ] 超时可配置且在默认值（10/30/60/300 s）下生效。
- [ ] 未知 `model_key` 不支持流式时按 `supports_stream=0` 处理的行为已在 TEST-PLAN 用例覆盖（不崩溃、给出明确提示）。

### 3.9 FR-009 多供应商与多模型配置管理

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 1（后端/数据）+ Sprint 3（供应商 UI）；TASK-015–028、043–056 |
| 基线依据 | §6.2、§7.1、ADR-013、ADR-018 |

**描述**：提供多供应商、多模型的统一配置管理。内置 5 个供应商（`is_builtin=1`，`credential_ref`/`key_hint` 为空，配置后写入）：`openai` / OpenAI / `OPENAI_COMPATIBLE` / `https://api.openai.com/v1`；`deepseek` / DeepSeek / `OPENAI_COMPATIBLE` / `https://api.deepseek.com/v1`；`anthropic` / Anthropic / `ANTHROPIC` / `https://api.anthropic.com`；`gemini` / Google Gemini / `GEMINI` / `https://generativelanguage.googleapis.com/v1beta`；`openai-compatible` / 自定义 OpenAI 兼容 / `OPENAI_COMPATIBLE` / 空字符串（用户填写）。能力：供应商 CRUD、连通性测试（`POST /api/v1/providers/{id}/test`，优先走模型列表以避免对话费用）、模型同步（`POST /api/v1/providers/{id}/models/sync`，upsert 并返回 `{imported,updated,items}`）、手工增删改模型、模型启停/默认/温度/上下文窗口/最大输出、排序、聚合模型选择器（`GET /api/v1/models?enabledOnly=true`）。列表接口永不含明文 Key，仅返回 `hasCredential` 与 `keyHint`（末 4 位）。

**用户故事**：作为用户，我希望在一个页面里管理我的多个 AI 账号与模型，测试哪个 Key 可用、同步供应商模型列表、设置默认模型，并在问答页直接切换模型，以便按场景选择最合适的模型。

**交互流程**：
1. 用户进入 `/providers`，看到内置供应商列表（名称、协议、`hasCredential`、`keyHint`、模型数、启用状态）。
2. 新建/编辑供应商：填写名称、协议、Base URL、可选 `extra_headers`、API Key；保存后服务端写凭据并返回掩码信息。
3. 点击"测试连通性"→ 后端请求供应商模型列表（优先）或轻量探活，返回 `{ok,latencyMs,models?}`；失败展示错误码。
4. 点击"同步模型"→ 拉取远端模型并 upsert，展示导入/更新数量；不支持模型列表的供应商提示手工添加。
5. 模型管理：启用/禁用、设为默认、调整显示名/温度/上下文窗口/最大输出/排序。
6. 问答页模型选择器读取聚合模型列表；默认模型来自 `ai.defaultProviderId` + `ai.defaultModelKey` 设置。

**边界**：
- 内置供应商全部可编辑、可禁用；Key 按 provider 粒度（ADR-013）；`openai-compatible` 行用于自定义兼容端点。
- 删除供应商级联删除其模型并清理凭据；删除失败返回 `CONFIG_CREDENTIAL_DELETE_FAILED`。
- 不做代理/网络路由配置页、不做额度计费统计（V0.1 不做 `/stats/**`）；不做供应商账号 OAuth 登录。
- 列表接口不得返回 `apiKey` 明文、不得返回 `credential_ref` 原文（仅掩码提示）。
- 生产环境 `base_url` 仅允许 `https://`；仅 `ICP_ENV=dev` 且目标为 loopback（127.0.0.1/localhost）的测试桩允许 `http://`（ADR-018）；生产构建不得存在该分支。
- 未配置可用供应商时，问答页引导去配置（见 FR-011）。

> 设计补充：基线 §7.1 给出同步返回 `{imported,updated,items}` 但未规定"远端已消失模型"的处理；本文统一约定：**不物理删除、不自动禁用/启用远端已消失模型，保留用户手工覆盖**，避免误删本地手工配置。

**默认设置项（`app_setting` 种子，逐字对齐基线 §6.2）**：

| 设置键 | 默认值 | 说明 |
|---|---|---|
| `app.theme` | `system` | 主题（system/light/dark） |
| `app.language` | `zh-CN` | 界面语言（V0.1 仅 `zh-CN`） |
| `ai.defaultProviderId` | （空字符串） | 默认供应商 ID，用户配置后写入 |
| `ai.defaultModelKey` | （空字符串） | 默认模型 key，用户配置后写入 |
| `chat.contextMessageLimit` | `20` | 上下文携带的最近 `COMPLETED` 消息条数 |
| `chat.autoTitle` | `true` | 新会话按问题前 30 字自动标题 |
| `ui.floating.opacity` | `0.92` | 悬浮窗透明度（范围 0.6–1.0） |
| `ui.floating.alwaysOnTop` | `true` | 悬浮窗默认置顶 |
| `ui.shortcut.toggleFloating` | `CommandOrControl+Shift+Space` | 显示/隐藏悬浮窗 |
| `ui.shortcut.quickSend` | `CommandOrControl+Shift+Enter` | 快速发送 |
| `privacy.logPromptContent` | `false` | 是否将提示词/回答正文写入日志（默认关闭） |
| `tray.enabled` | `true` | 启用系统托盘 |

**验收标准**：
- [ ] 首次启动后供应商列表含上述 5 条，`code/name/protocol/base_url` 逐字一致，`is_builtin=1`。
- [ ] 供应商新增/编辑/删除成功；删除后其模型被级联删除且凭据被清理。
- [ ] 测试连通性返回 `ok/latencyMs`，失败返回稳定错误码与可读提示；不产生对话费用（优先模型列表）。
- [ ] 同步模型返回 `imported/updated/items`；重复同步不产生重复模型（`UNIQUE(provider_id, model_key)` 生效）。
- [ ] 模型默认/启用/温度/上下文窗口/最大输出的修改持久化并在重启后保留。
- [ ] `GET /api/v1/providers`、`GET /api/v1/providers/{id}`、`GET /api/v1/models` 响应中无明文 Key（用已知 Key 字符串全局搜索验证）。
- [ ] 禁用的供应商/模型在问答发起时返回 `AI_PROVIDER_DISABLED`，前端可引导启用。
- [ ] 生产环境保存/使用 `http://` 的 `base_url` 被拒绝并提示；仅 `ICP_ENV=dev` 且目标为 loopback 的测试桩允许 `http://`（ADR-018）。

### 3.10 FR-010 Windows 安全密钥管理

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 1（TASK-015–TASK-028） |
| 基线依据 | 基线 §9 第 2 条、ADR-006、ADR-019 |

**描述**：API Key 明文只允许存在于三处：(a) 用户输入框、(b) Java 进程内存、(c) Windows Credential Manager。使用 JNA 调用 `Advapi32Util.credRead/credWrite/credDelete` 写入：`CRED_TYPE_GENERIC`、`Persist=LOCAL_MACHINE`、target `InterviewCopilot:ai-provider:<providerCode>`、用户名 `interview-copilot`。CredMan 写入失败时默认不保存并返回错误；仅经用户明确确认后降级 DPAPI（`CryptProtectData`，用户级）写入 `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`，并在设置页持续展示"降级存储"状态（ADR-019）。渲染进程/主进程/数据库/日志均无明文。`GET` 接口仅返回 `hasCredential` 与 `keyHint`；错误消息脱敏（`sk-...`、`Bearer ...`、`x-api-key` 值）。

**用户故事**：作为用户，我希望 API Key 由 Windows 系统凭据保护，而不是躺在明文配置或数据库里；即使我导出/查看日志或数据库，也看不到 Key，以便安心在共用电脑上使用。

**交互流程**：
1. 用户在供应商编辑页输入 API Key（输入框默认掩码显示）。
2. 前端提交 `POST /api/v1/providers` 或 `PUT /api/v1/providers/{id}`（body 含 `apiKey`）→ Java 侧校验 → 调用 `CredentialService` 写入 CredMan。
3. 写入成功返回 `hasCredential:true` 与 `keyHint`（末 4 位）；失败返回 `CONFIG_CREDENTIAL_WRITE_FAILED` 并提示（不落明文）。
4. 真正发起 AI 请求前，`CredentialService` 读出并解密为内存字符串，仅传给适配器，用后不缓存明文（可缓存 ≤5 min 并支持失效）。
5. 删除供应商时删除对应凭据；失败返回 `CONFIG_CREDENTIAL_DELETE_FAILED`。
6. CredMan 写入失败时默认不保存并提示（`CONFIG_CREDENTIAL_WRITE_FAILED`）；仅经用户明确确认后才降级写入 DPAPI 文件，设置页持续展示"已降级为 DPAPI（用户级）"状态；启动时不阻塞应用，仅禁用保存并提示（ADR-019）。

**边界**：
- 不提供明文 Key 的导出/复制/查看功能（不可逆，不展示原文）；不提供 Key 同步/备份到云端。
- 渲染进程与 Electron 主进程不接触 Key 明文；preload 不暴露任何读写 Key 的接口。
- 凭据写入失败默认不保存、不回退为明文文件；仅经用户明确确认后才可降级 DPAPI（ADR-019）。
- 日志与异常 message 必须脱敏；`ai_call_log` 不存内容/Key。
- 不做 Windows Hello/生物识别解锁（V0.1 不做）；不做多 Key 轮换池。

**验收标准**：
- [ ] 配置 Key 后 Windows Credential Manager 存在 target `InterviewCopilot:ai-provider:<providerCode>` 的凭据（凭据管理器人工核验）。
- [ ] `GET /api/v1/providers` 与详情接口仅返回 `hasCredential`/`keyHint`，不含明文或 `credential_ref` 原文。
- [ ] 数据库文件与日志文件全文检索不到已配置的 Key 明文（含 `sk-`/`Bearer` 模式）。
- [ ] 删除供应商后对应 CredMan 条目消失；删除失败场景返回 `CONFIG_CREDENTIAL_DELETE_FAILED`。
- [ ] 模拟 CredMan 写入失败：默认不保存并提示；用户明确确认后降级 DPAPI 写入成功，设置页持续显示降级状态，应用不崩溃、不阻塞启动（ADR-019）。
- [ ] 无可用凭据时问答请求返回 `CONFIG_KEY_UNAVAILABLE`。
- [ ] 异常/日志中 Key 与 Authorization 头被掩码（`sk-****` 形式）或完全移除。

### 3.11 FR-011 AI 问答

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 1（服务端）+ Sprint 2（问答 UI）；TASK-015–028、029–042 |
| 基线依据 | §7.1、§7.2、§8 |

**描述**：核心问答闭环。前端在 `/` 页输入问题并选择模型，调用 `POST /api/v1/chat/completions`（`requestId` 必填且全局唯一，重复返回 409 `COMMON_CONFLICT`；`sessionId` 可空，为空则自动建会话，标题取问题前 30 字；`providerId`+`modelKey` 必填且须启用、有可用凭据；`stream=false` 时返回普通 JSON `{message:{...}}`）。服务端持久化 `chat_session`/`chat_message`，消息状态 `PENDING → STREAMING → COMPLETED | FAILED | CANCELLED`；按 `systemPrompt(会话覆盖 > 模板 > 默认)` + 最近 `chat.contextMessageLimit`（默认 20）条 `COMPLETED` 消息 + 当前问题装配上下文；内置提示词 `QA_DEFAULT`。场景字段 `scene=QA`。取消通过 `POST /api/v1/chat/requests/{requestId}/cancel`。

**用户故事**：作为求职者，我希望输入一个问题后得到结构化的面试级回答，可以持续追问、可以回看，并且在出错时知道是网络、Key 还是供应商的问题，以便把练习时间花在内容上而不是排障上。

**交互流程**：
1. 用户进入 `/`，选择供应商/模型（默认来自设置），在输入区输入问题。
2. 空问题或纯空白不允许发送（发送按钮禁用）；已配置无可用供应商时展示引导（见 FR-009/FR-003）。
3. 点击发送：前端生成 `requestId`，乐观插入用户消息与助手占位消息（`STREAMING`），发起 SSE 请求（见 FR-012）。
4. 服务端自动建会话（如无 `sessionId`）并写入用户消息，按 `chat.autoTitle=true` 以问题前 30 字生成标题。
5. 上下文装配与截断按 §3.8 规则执行；超过字符预算时截断最旧消息并记录日志。
6. 完成：助手消息 `COMPLETED`，记录 `latency_ms`/tokens；失败：`FAILED` 并写入 `error_code`/`error_message`；取消：`CANCELLED` 且保留已生成内容。
7. 用户可继续追问，上下文自动携带最近 20 条 `COMPLETED` 消息。

**边界**：
- 仅文本问答；不支持图片、文件、语音、代码执行、联网检索（V0.1 不做）。
- 不做"直接给答案作弊"类特殊提示词；内置 `QA_DEFAULT` 为面试问答教练定位（完整模板文本见 AI-INTEGRATION.md）。
- 不记录提示词/回答正文到日志；`privacy.logPromptContent=false` 默认生效；`ai_call_log` 不含内容。
- 不做多轮会话自动摘要；上下文超限策略固定为"截断最旧消息 + 日志"，不静默超限。
- 错误映射（上游 → 错误码）：401/403 → `AI_PROVIDER_AUTH_FAILED`；429 → `AI_PROVIDER_RATE_LIMITED`；超时 → `AI_PROVIDER_TIMEOUT`；连接/DNS → `AI_PROVIDER_CONNECT_FAILED`；不可解析 → `AI_PROVIDER_BAD_RESPONSE`；上下文超限 → `AI_PROVIDER_CONTEXT_TOO_LONG`；供应商/模型禁用 → `AI_PROVIDER_DISABLED`；凭据缺失 → `CONFIG_KEY_UNAVAILABLE`。
- 不做自动重发重复内容（避免重复回答），重试由用户显式触发；`error.retryable=true` 时前端展示"重试"按钮。
- 会话标题生成失败不阻断问答（降级为默认标题）。

> 设计补充：基线未定义"空问题"与"无可用供应商"的交互；本文约定空问题禁止提交、无可用供应商时在问答页展示"去配置供应商"引导，二者不新增错误码、不改变接口契约。

**验收标准**：
- [ ] 正常提问返回流式回答并落库：`chat_session` 与两条 `chat_message` 记录存在，助手消息 `status=COMPLETED`。
- [ ] 未传 `sessionId` 时自动创建会话，标题为问题前 30 字（`chat.autoTitle=true`）。
- [ ] 重复 `requestId` 返回 409 `COMMON_CONFLICT`，不产生重复消息。
- [ ] 未启用/无凭据的供应商/模型在请求前被拒绝，错误码正确（`AI_PROVIDER_DISABLED`/`CONFIG_KEY_UNAVAILABLE`）。
- [ ] `stream=false` 时返回普通 JSON `{message:{...}}` 且消息落库。
- [ ] 上下文按最近 20 条 `COMPLETED` 消息装配；超预算截断最旧消息且有日志，不静默超限。
- [ ] 服务端 401/403、429、超时、连接失败、无法解析等场景返回 §3.8 映射的错误码，前端展示中文文案 + 错误码 + 重试入口。
- [ ] 取消后消息状态 `CANCELLED` 且保留已生成内容；重新提问可正常继续。
- [ ] 空问题/纯空白无法提交（前端禁用 + 后端校验）。

### 3.12 FR-012 SSE 流式回答

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 1（SSE 服务端）+ Sprint 2（流式 UI）；TASK-015–028、029–042 |
| 基线依据 | §7.3、§10、ADR-007 |

**描述**：`POST /api/v1/chat/completions` 以 SSE 返回，`Content-Type: text/event-stream;charset=UTF-8`、`Cache-Control: no-cache`、`X-Accel-Buffering: no`；每 15 s 发送注释心跳 `: ping`。事件协议：`start`（`requestId/sessionId/userMessageId/assistantMessageId`）、`delta`（`content`）、`reasoning`（`content`）、`usage`（`promptTokens/completionTokens/totalTokens`）、`done`（`assistantMessageId/finishReason/latencyMs`）、`error`（`code/message/retryable`）。`finishReason`：`stop | length | cancelled | error`；取消时服务端发 `done` 且 `finishReason=cancelled`；流内错误只发 `error` 后立即结束，不再发 `done`。客户端用 `fetch` + `ReadableStream` 解析（不用 `EventSource`，ADR-007），支持 `AbortController`；客户端断开（`SseEmitter.onCompletion/onError`）取消上游请求并将消息标记 `CANCELLED`。渲染侧按 50 ms 或 24 字符批量 flush 到响应式变量，Markdown 增量渲染节流 80 ms，用户上滚时暂停自动滚动并显示"回到底部"。

**用户故事**：作为用户，我希望回答像打字一样逐字出现、长回答滚动流畅、随时可以取消，并且在网络抖动/供应商超时时保留已生成内容、不丢已有信息。

**交互流程**：
1. 前端 `useSseChat` 发起 `fetch`（携带 `X-ICP-Token`、`AbortController.signal`）。
2. 收到 `start`：用 `assistantMessageId` 绑定占位消息，进入流式状态。
3. 收到 `delta`/`reasoning`：进入缓冲队列，按 50 ms 或 24 字符批量更新；Markdown 渲染节流 80 ms；自动滚动跟随（用户上滚则暂停）。
4. 每 15 s 收到心跳 `: ping` 时刷新"仍在生成"状态，避免长时间无输出被误判卡死。
5. 收到 `usage`：记录/展示 token 用量（可选）。
6. 收到 `done`：消息置为完成；`finishReason=length` 提示"回答被截断"；`finishReason=cancelled` 保留内容并标记取消。
7. 收到 `error`：停止渲染，保留已生成内容，展示错误码/文案/重试（`retryable` 决定是否展示重试）。
8. 用户点击"停止"→ 调用取消接口 + `AbortController.abort()`；消息 `CANCELLED`。
9. 客户端意外断开：服务端感知后取消上游请求并标记 `CANCELLED`。

**边界**：
- 不使用 `EventSource`（不支持 POST/自定义头/AbortController）；不引入 WebSocket。
- 不做断点续传/自动重连（流中断不自动重试，避免重复内容）；用户可手动重试。
- 错误事件后不得再发 `done`；`finishReason` 仅允许四种取值。
- 流式渲染不得阻塞输入框；长列表滚动不得因渲染导致明显掉帧。
- 上游 `reasoning` 内容如提供则单独展示（可折叠），不混入正文 Markdown 渲染。
- 前端不得把 SSE 原始行直接 `innerHTML`；必须经 FR-016 清洗链路。

**验收标准**：
- [ ] 六类事件（`start/delta/reasoning/usage/done/error`）均可被解析且字段正确；未知事件被忽略不崩溃。
- [ ] 心跳 `: ping` 每 15 s 出现（可用调试代理/日志验证）。
- [ ] 取消：调用 `POST /api/v1/chat/requests/{requestId}/cancel` 后流结束、消息 `CANCELLED`、已生成内容保留。
- [ ] 错误：流内错误只收到 `error` 且流结束；前端保留已生成内容并展示错误码/文案/重试。
- [ ] 客户端断开（关窗口/断网模拟）后服务端取消上游请求，无悬挂线程/连接泄漏。
- [ ] 流式渲染批量 flush（50 ms/24 字符）与 Markdown 节流（80 ms）生效；长回答（≥10,000 字符）无界面冻结（见 §4.1）。
- [ ] 用户上滚后自动滚动暂停并出现"回到底部"按钮；点击后恢复跟随。
- [ ] 完成/取消/失败三种终态均正确落库（`COMPLETED`/`CANCELLED`/`FAILED`）。

### 3.13 FR-013 悬浮窗

| 项 | 内容 |
|---|---|
| 优先级 | P1 |
| 所属 Sprint | Sprint 3（TASK-043–TASK-056） |
| 基线依据 | §5、§9、§10 |

**描述**：提供独立悬浮窗：`frameless`、`alwaysOnTop`（默认开启，设置项 `ui.floating.alwaysOnTop=true`）、可拖拽（`-webkit-app-region: drag`）、默认尺寸 520×420（允许 380×260–900×720）、`skipTaskbar:false`、关闭即隐藏；透明度可调 0.6–1.0（默认 `ui.floating.opacity=0.92`）。悬浮窗加载路由 `/floating`（`FloatingLayout` + `FloatingView`），提供当前模型/会话的简要信息、问题输入与流式回答展示、复制与回主窗口入口。可通过 `icp:window:toggle-floating` 显示/隐藏；`icp:window:set-always-on-top`、`icp:window:set-opacity` 调整行为。位置与尺寸持久化到主进程 `window-state.json`。窗口常显产品名与"AI 辅助"标识，**不启用 `setContentProtection`**。

**用户故事**：作为用户，我希望在练习或（获授权的）面试过程中，用一个不遮挡主要内容的小窗口快速提问和查看回答，并且可以随时收起，不打断当前工作流。

**交互流程**：
1. 用户按 `CommandOrControl+Shift+Space` 或点击托盘"显示悬浮窗"→ 主进程显示悬浮窗并聚焦输入框。
2. 悬浮窗恢复上次位置/尺寸（`window-state.json`），超出可见屏幕时收敛到主显示器可见区域（见设计补充）。
3. 用户输入问题并发送，流式展示回答（复用 FR-011/FR-012 链路，与主窗口共享会话状态）。
4. 用户拖动标题区域移动窗口；调整透明度滑块（0.6–1.0）与置顶开关，变更即时生效并持久化（设置项）。
5. 点击关闭 → 窗口隐藏（不退出应用、不结束服务）；再次按快捷键重新显示。
6. 点击"回主窗口"→ 主进程显示主窗口并跳转 `/`。

**边界**：
- 不实现"幽灵模式"：悬浮窗始终可被用户感知，必须可通过快捷键显示/隐藏；不做对录屏/共享隐藏（红线 R-02）。
- 悬浮窗不显示系统托盘图标之外的其他隐藏入口；`skipTaskbar:false` 保证任务栏可见。
- 不记忆到不可见坐标；多显示器拔插后位置超出可见范围时收敛到主显示器工作区。
- 悬浮窗与主窗口共享同一后端会话；不做独立会话空间。
- 不启用无边框点击穿透（click-through）；不实现透明到不可见的极值（下限 0.6）。
- 不做悬浮窗独立设置页；透明度/置顶在设置页与悬浮窗内均可调整。

> 设计补充：基线未定义多显示器/分辨率变化后的悬浮窗位置修正策略；本文约定"超出可见工作区时收敛到主显示器可见区域"，仅影响窗口几何，不改变 §5 的尺寸/透明度契约。

**验收标准**：
- [ ] 快捷键 `CommandOrControl+Shift+Space` 可显示/隐藏悬浮窗；隐藏不退出应用，后端服务继续运行。
- [ ] 悬浮窗为 `frameless`、默认置顶、可拖拽、默认尺寸 520×420，可在 380×260–900×720 范围内调整。
- [ ] 透明度可在 0.6–1.0 调整并即时生效；默认 0.92；重启后保持。
- [ ] 关闭按钮隐藏窗口而非退出；任务栏可见（`skipTaskbar:false`）。
- [ ] 位置/尺寸在重启后恢复；屏幕分辨率变化后窗口不落在不可见区域。
- [ ] 标题/界面常显产品名与"AI 辅助"标识；代码中不存在 `setContentProtection(true)`。
- [ ] 悬浮窗内提问/流式回答/复制可用，且与主窗口会话数据一致。

### 3.14 FR-014 全局快捷键

| 项 | 内容 |
|---|---|
| 优先级 | P1 |
| 所属 Sprint | Sprint 3（TASK-043–TASK-056） |
| 基线依据 | §4、§5、§6.2、§10 |

**描述**：应用就绪后注册全局快捷键：`ui.shortcut.toggleFloating=CommandOrControl+Shift+Space`（显示/隐藏悬浮窗）、`ui.shortcut.quickSend=CommandOrControl+Shift+Enter`（快速发送）。IPC：`icp:shortcut:list` 返回 `{items:[{action,accelerator,registered}]}`；`icp:shortcut:update` 入参 `{action,accelerator}`，返回 `{ok, conflict?:string}`；触发时主进程发送事件 `icp:event:shortcut-triggered`，载荷 `{action:'toggle_floating'|'quick_send'}`。设置页展示当前快捷键、注册状态与冲突提示，支持修改并持久化到后端 `app_setting`；注册失败（被其他应用占用）必须可见可改。

**用户故事**：作为用户，我希望在任何应用前面都能用固定快捷键呼出/收起悬浮窗、快速发送当前问题，并能在快捷键被其他软件占用时看到冲突提示、改成自己顺手的组合。

**交互流程**：
1. 后端就绪、主窗口创建后，主进程读取设置中的快捷键并调用 `globalShortcut.register`。
2. 用户按 `CommandOrControl+Shift+Space`：主进程切换悬浮窗显隐，并向窗口发送 `icp:event:shortcut-triggered {action:'toggle_floating'}`。
3. 用户按 `CommandOrControl+Shift+Enter`：若悬浮窗可见则聚焦其输入区并发送当前问题；若悬浮窗不可见则先显示悬浮窗并聚焦输入区，不自动发送空内容。
4. 用户在设置页点击快捷键输入框录入新组合 → `icp:shortcut:update` → 先注册新键再释放旧键；冲突时返回 `{ok:false, conflict:'...'}` 并保留旧键。
5. 设置持久化成功后重启应用仍生效；注册失败的快捷键在列表中标记 `registered:false` 并给出提示。

**边界**：
- 仅两个全局快捷键（`toggle_floating`、`quick_send`），不做任意数量自定义动作。
- 快捷键必须可通过设置页查看与修改；不得存在隐藏快捷键。
- 冲突/注册失败不得静默：至少一处 UI 可见（设置页 + 触发无效时的提示）。
- 退出时 `globalShortcut.unregisterAll()`，避免占用系统快捷键。
- 不使用键盘钩子/键鼠模拟（红线 R-03）；仅使用 Electron `globalShortcut` 标准能力。
- Windows 系统级保留组合（如 `Win+L`、`Ctrl+Alt+Del`）不允许设置，冲突即提示。

> 设计补充：基线只给出 `quick_send` 动作名与默认按键，未定义其行为；本文约定"悬浮窗可见则聚焦并发送当前输入，不可见则先显示悬浮窗并聚焦、不自动发送空内容"，避免误发空消息。

**验收标准**：
- [ ] 默认快捷键 `CommandOrControl+Shift+Space` 可切换悬浮窗；`CommandOrControl+Shift+Enter` 可按约定触发快速发送行为。
- [ ] `icp:shortcut:list` 返回两条记录及 `registered` 状态；`icp:shortcut:update` 成功时新键生效、旧键释放。
- [ ] 故意占用组合键后更新返回 `conflict` 非空，设置页显示冲突，原快捷键不丢失。
- [ ] 修改后的快捷键持久化，重启应用仍生效。
- [ ] 设置页常显快捷键列表与当前注册状态；不存在隐藏快捷键。
- [ ] 退出应用后快捷键释放，其他程序可正常使用该组合。

### 3.15 FR-015 历史会话

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 2（TASK-029–TASK-042） |
| 基线依据 | §6.1、§7.1 |

**描述**：`/history` 与问答页会话列表提供历史会话管理：分页列表（`page`/`size`）、关键字搜索（`keyword`）、归档过滤（`archived`）、置顶（`pinned`）、改名、归档、删除（级联消息）、清空消息；会话详情含最近消息条数；消息列表支持 `afterSeq` 增量拉取。`chat_session` 记录 `title`、`scene`、`provider_id`、`model_key`、`prompt_code`、`system_prompt`、`message_count`、`pinned`、`archived`、`created_at`、`updated_at`、`last_message_at`。默认按"置顶优先、其余按 `last_message_at` 倒序"展示（设计补充）。删除/清空为破坏性操作，需二次确认。

**用户故事**：作为用户，我希望几周后还能找到"当时那个 JVM 问题"的回答，能置顶重要会话、归档已结束的面试准备，并且删除时知道消息会一起清理，以便把历史当作个人面试知识库使用。

**交互流程**：
1. 用户进入 `/history`，看到分页会话列表（置顶优先、按最后消息时间倒序）。
2. 输入关键字搜索标题/消息内容（按 API 约定 `keyword`），结果分页展示。
3. 点击会话进入详情，加载消息列表（`afterSeq` 增量用于轮询/恢复）。
4. 操作：改名（PATCH）、置顶/取消置顶、归档/取消归档、删除（确认后级联删除消息）、清空消息（确认后保留会话）。
5. 问答页侧边会话列表与历史页状态同步（同一 Pinia store + 后端数据）。
6. 空态：无会话时展示引导"新建提问"；搜索无结果展示空结果提示。

**边界**：
- 不做跨设备同步、不做导入/导出文件（V0.1 不做）、不做批量删除；不提供自动清理策略（保留由用户显式删除）。
- 删除会话必须级联删除消息（`ON DELETE CASCADE`）；归档不影响数据，仅从默认列表隐藏。
- 分页 `size` 默认 20、最大 100；`keyword` 搜索范围按 API.md 定义（至少标题）。
- 会话标题自动生成（前 30 字）可被用户改名覆盖；`chat.autoTitle=true` 时不重复覆盖用户已改名标题。
- 消息增量拉取以 `seq` 为准（`UNIQUE(session_id, seq)`）。

> 设计补充：基线未定义历史列表排序规则；本文约定"置顶优先、其余按 `last_message_at` 倒序"，与索引 `idx_chat_session_last(last_message_at DESC, archived)` 一致。

**验收标准**：
- [ ] 会话列表分页正确（`items/total/page/size`），排序符合"置顶优先 + `last_message_at` 倒序"。
- [ ] 关键字搜索返回匹配会话；无结果时有空结果提示。
- [ ] 改名、置顶、归档操作持久化并在重启后保留；归档会话在默认列表隐藏、归档筛选下可见。
- [ ] 删除会话有二次确认，确认后会话与其消息均被删除；取消则不删除。
- [ ] 清空消息后会话保留、`message_count` 归零、消息列表为空。
- [ ] 消息列表 `afterSeq` 增量拉取只返回更大 `seq` 的消息，不重复不遗漏。
- [ ] 会话详情、消息内容与问答页/后端数据一致；空态与加载态正常。

### 3.16 FR-016 Markdown 渲染

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 2（TASK-029–TASK-042） |
| 基线依据 | 基线 §9 第 6 条、§10 |

**描述**：AI 输出以 Markdown 渲染：`markdown-it` 15.0.3 渲染 + `highlight.js` 11.12.0 代码高亮 + `DOMPurify` 3.5.0 清洗后再 `v-html`。支持标题、列表、表格、引用、行内代码、代码块、粗体/斜体、链接；代码块带语言标识与高亮；Markdown 图片默认转为链接（不加载远程图片）；外链点击需二次确认，且仅通过 `icp:app:open-external` 打开 http/https。流式渲染时增量 Markdown 节流 80 ms，避免每个 delta 全量重排。

**用户故事**：作为用户，我希望 AI 回答里的代码、表格、要点排版清晰、代码高亮可读，并且我点击链接或复制内容时不会被恶意内容攻击、不会加载可疑远程资源。

**交互流程**：
1. 收到 `delta` 累积内容 → 节流 80 ms 触发 Markdown 渲染。
2. Markdown 渲染：markdown-it 转 HTML → highlight.js 高亮代码块 → DOMPurify 清洗 → `v-html` 挂载。
3. 代码块展示语言标签与"复制代码"按钮（复制行为见 FR-017）。
4. 用户点击外链：弹出确认（显示域名）→ 确认后 `icp:app:open-external` 仅打开 http/https；取消不动作。
5. Markdown 图片：不渲染 `<img>` 远程地址，转为"图片链接"文本，点击按外链逻辑处理。
6. 渲染异常/内容为空时展示纯文本兜底，不出现白屏。

**边界**：
- 禁止直接渲染未清洗 HTML；禁止启用 markdown-it 的 `html:true` 造成原始 HTML 注入。
- 不允许远程图片/远程字体/远程脚本加载（CSP `img-src 'self' data:`、`script-src 'self'`）。
- 不支持 iframe/video/embed；不支持数学公式渲染（V0.1 不做）。
- 流式渲染节流固定 80 ms（基线 §10），不做逐 delta 全量重渲染。
- `reasoning` 内容与正文分开渲染/折叠，不进入正文 HTML 管道前必须同样清洗。

**验收标准**：
- [ ] 标题、列表、表格、引用、行内代码、代码块、粗体/斜体、链接渲染正确；代码块高亮生效。
- [ ] 构造含 `<script>`、`<img onerror=...>`、`javascript:` 链接、`<iframe>` 的 AI 输出，渲染后无脚本执行、无事件属性、危险协议被移除（XSS 用例通过）。
- [ ] 渲染后的 DOM 中存在 `img` 远程地址时被拦截（CSP 生效），控制台无远程图片请求。
- [ ] 外链点击出现确认，确认后调用 `icp:app:open-external` 且仅 http/https 通过；非法 URL 被拒绝。
- [ ] 流式长回答渲染节流 80 ms 生效，无明显卡顿（结合 §4.1 性能验收）。
- [ ] 空内容/纯代码/超长单行等边界输入不导致渲染异常或白屏。

### 3.17 FR-017 复制答案

| 项 | 内容 |
|---|---|
| 优先级 | P1 |
| 所属 Sprint | Sprint 2（TASK-029–TASK-042） |
| 基线依据 | §5、§10 |

**描述**：回答消息提供"复制"操作：优先调用 Electron 剪贴板 `window.icp.clipboard.writeText`（IPC `icp:clipboard:write-text`，入参 `{text}`，返回 `{ok}`），失败时降级 `navigator.clipboard.writeText`；成功后展示"已复制"轻提示，失败展示可读错误提示。代码块提供独立"复制代码"按钮，复制纯代码文本（不含高亮 HTML）。复制内容为原始 Markdown 文本（代码块复制为纯代码）。

**用户故事**：作为用户，我希望一键把有用的回答或某段代码复制到笔记/IDE 里，复制失败时能得到明确提示而不是"点了没反应"。

**交互流程**：
1. 消息气泡悬停/工具栏出现"复制"按钮（回答完成后可用；生成中可复制已生成部分）。
2. 点击复制 → 调用 `window.icp.clipboard.writeText(text)`。
3. 成功 → 按钮/Toast 显示"已复制"（2 s 后恢复）；失败 → 尝试 `navigator.clipboard.writeText`。
4. 两者都失败 → 展示"复制失败，请手动选择文本"提示，不静默。
5. 代码块"复制代码"复制该代码块原文；不复制行号/高亮标记。

**边界**：
- 只写剪贴板，不读取剪贴板（不请求剪贴板读取权限，不做剪贴板历史/监听）。
- 不做自动复制（用户明确点击才复制）；不做"复制后自动发送/粘贴到其他应用"（红线 R-03）。
- 复制内容中的 Markdown 标记按原文复制，不做富文本（HTML）剪贴板写入。
- 大文本（≥10,000 字符）复制不得截断；超长文本按 Windows 剪贴板能力处理并给出提示（若失败）。
- 提示不得遮挡输入区，2 s 后自动恢复。

**验收标准**：
- [ ] 点击复制调用了 `icp:clipboard:write-text` 且剪贴板内容与消息原文一致（含换行/代码块）。
- [ ] 模拟 IPC 不可用时降级 `navigator.clipboard` 成功复制。
- [ ] 两种通道都失败时展示失败提示，不静默失败。
- [ ] 代码块复制得到纯代码文本，不含 HTML 标签/行号。
- [ ] 复制 10,000 字符长文本内容完整、无截断。
- [ ] 复制操作不读取剪贴板、不产生权限弹窗。

### 3.18 FR-018 Windows 安装包

| 项 | 内容 |
|---|---|
| 优先级 | P0 |
| 所属 Sprint | Sprint 0 骨架（TASK-012）+ Sprint 4 收口（TASK-057–064） |
| 基线依据 | §11、ADR-010、ADR-011 |

**描述**：使用 `electron-builder` 26.18.0 生成 NSIS 安装包：`appId=com.interviewcopilot.desktop`、`productName=Interview Copilot`、`artifactName=InterviewCopilot-${version}-${arch}-setup.${ext}`；NSIS 非一键安装、`perMachine=false`、允许修改安装目录、创建桌面与开始菜单快捷方式、`deleteAppDataOnUninstall=false`（卸载默认保留用户数据并在卸载页说明）；`extraResources` 映射 `server/app.jar` 与 `runtime/**`；`files` 仅 `out/**`；`asar:true`。内置 JRE 用 `jlink` 从 Temurin 21 的 jmods 裁剪（模块：`java.base,java.logging,java.naming,java.management,java.sql,java.net.http,jdk.crypto.ec,jdk.unsupported,java.security.jgss`；`--strip-debug --no-header-files --no-man-pages --compress=2`），产物必须通过"用内置 java 启动 jar + `/health` 200"验证；jlink 失败回退完整 JRE 并在文档记录。安装包**不签名**（ADR-011），SmartScreen 提示属预期，DEPLOYMENT.md 必须说明。版本号 `0.1.0` 在三处一致（根 `package.json`、`apps/desktop/package.json`、`apps/server/pom.xml`）。

**用户故事**：作为用户，我希望像安装普通 Windows 软件一样安装（可改目录、有快捷方式、不需要另装 Java），卸载后我的历史数据还在；作为发布负责人，我希望构建可复现、版本号一致、安装包命名规范。

**交互流程**：
1. 构建：`npm run build:server` → `mvn -f apps/server/pom.xml -DskipTests package` 产出 `apps/server/target/interview-copilot-server-0.1.0.jar`。
2. `npm run build:jre` → `jlink` 产出 `build/jre`，并用内置 java 启动 jar + `GET /api/v1/health` 200 验证。
3. `npm run build:installer` → electron-builder 打包，产物命名 `InterviewCopilot-0.1.0-x64-setup.exe`（按模板生成）。
4. 用户运行安装包：选择安装目录（默认按用户目录）→ 安装 → 桌面/开始菜单快捷方式创建。
5. 首次启动：单实例 → 启动画面 → 托管 Java → 健康检查 → 主窗口（FR-002/FR-007）。
6. 卸载：控制面板卸载 → 保留 `%APPDATA%\InterviewCopilot` → 卸载页说明数据保留；如需彻底清理由用户手动删除数据目录。

**边界**：
- 不签名（ADR-011），不提供自动更新（V0.1 不做），不做增量升级/回滚安装器（回滚流程见 DEPLOYMENT.md）。
- 仅 Windows x64；不发布 macOS/Linux/x86/ARM64。
- 不安装系统服务、不写系统级注册表自启、不要求管理员权限（`perMachine=false`）。
- 内置 JRE 的模块集合固定；若 jlink 失败回退完整 JRE 必须记录体积与原因，不得静默替换。
- 安装包内不得包含开发证书/签名私钥/测试 Key/`.env` 等敏感文件。
- SmartScreen 风险必须在 DEPLOYMENT.md 与用户说明中明示；不得宣称"已签名/已通过安全认证"。

**验收标准**：
- [ ] `build:server`、`build:jre`、`build:installer` 全链路可执行并产出安装包；产物命名符合 `InterviewCopilot-${version}-${arch}-setup.${ext}`。
- [ ] 安装包安装后桌面 + 开始菜单快捷方式存在，安装目录可自定义，`perMachine=false` 生效（普通用户可安装）。
- [ ] 内置 JRE 能启动 `interview-copilot-server-0.1.0.jar` 且 `GET /api/v1/health` 返回 200（jlink 成败均有记录）。
- [ ] 版本号 `0.1.0` 在根 `package.json`、`apps/desktop/package.json`、`apps/server/pom.xml` 三处一致。
- [ ] 安装 → 启动 → 主窗口 → `/health` UP → DB 迁移成功 → 配置 Key → 提问流式 → 复制 → 历史持久化 → 悬浮窗/快捷键 → 退出无残留 → 卸载保留数据（§11 冒烟清单全通过）。
- [ ] 卸载后 `%APPDATA%\InterviewCopilot` 数据仍在；卸载页说明可见。
- [ ] 安装包不含源码 map/测试 Key/证书等敏感文件；未签名事实在 DEPLOYMENT.md 与用户说明中说明。
- [ ] 在 Windows 10 21H2 与 Windows 11（x64）各执行一次安装冒烟（若环境可得；不可得须在 TEST-PLAN 标注为未覆盖风险）。

### 3.19 需求追溯矩阵

| FR | 基线章节 | Sprint / 任务范围 | 关联文档 |
|---|---|---|---|
| FR-001 | §2、§3、§11 | Sprint 0：TASK-001–TASK-004 | DEVELOPMENT.md |
| FR-002 | §4、§5 | Sprint 0：TASK-009 | ELECTRON.md |
| FR-003 | §5、§10 | Sprint 0：TASK-010 | ELECTRON.md |
| FR-004 | §4、§7、§9 | Sprint 0：TASK-005/TASK-006/TASK-008 | API.md、SECURITY.md |
| FR-005 | §6、ADR-009/014 | Sprint 0：TASK-007 | DATABASE.md、ER-DIAGRAM.md |
| FR-006 | §6.3、ADR-004 | Sprint 0：TASK-007 | DATABASE.md |
| FR-007 | 基线 §4、§9、ADR-010、ADR-017 | Sprint 0：TASK-011 | ELECTRON.md、ARCHITECTURE.md |
| FR-008 | §8、ADR-008 | Sprint 1：TASK-015–TASK-028 | AI-INTEGRATION.md |
| FR-009 | §6.2、§7.1、ADR-013、ADR-018 | Sprint 1：TASK-015–028；Sprint 3：TASK-043–056 | API.md、AI-INTEGRATION.md |
| FR-010 | 基线 §9 第 2 条、ADR-006、ADR-019 | Sprint 1：TASK-015–TASK-028 | SECURITY.md、API.md |
| FR-011 | §7.1、§7.2、§8 | Sprint 1：TASK-015–028；Sprint 2：TASK-029–042 | API.md、AI-INTEGRATION.md |
| FR-012 | §7.3、ADR-007 | Sprint 1：TASK-015–028；Sprint 2：TASK-029–042 | API.md、ELECTRON.md |
| FR-013 | §5、§9 | Sprint 3：TASK-043–TASK-056 | ELECTRON.md、SECURITY.md |
| FR-014 | §4、§5、§6.2 | Sprint 3：TASK-043–TASK-056 | ELECTRON.md |
| FR-015 | §6.1、§7.1 | Sprint 2：TASK-029–TASK-042 | API.md、DATABASE.md |
| FR-016 | 基线 §9 第 6 条、§10 | Sprint 2：TASK-029–TASK-042 | SECURITY.md、ELECTRON.md |
| FR-017 | §5、§10 | Sprint 2：TASK-029–TASK-042 | ELECTRON.md |
| FR-018 | §11、ADR-010/011 | Sprint 0：TASK-012；Sprint 4：TASK-057–064 | DEPLOYMENT.md |

---

## 4. 非功能需求

### 4.0 验收约定

- 性能指标默认以基线 §1 实测环境为参考机，取 **P95**（另有说明除外）；"冷启动""首字延迟"等以主进程/渲染进程打点日志时间戳 + 秒表复核测量。
- 性能数值唯一口径：冷启动、后端就绪、首字延迟分别以 **NFR-PERF-01、NFR-PERF-03、NFR-PERF-04** 为准；全文其他位置只引用编号，不另写数值（如 NFR-PERF-01 冷启动 ≤10 s、NFR-PERF-03 后端就绪 ≤15 s）。
- 本节目标值为**验收目标**，不代表当前已达成；V0.1 发布前须由 TEST-PLAN.md 定义用例并形成实测记录（见 §6.3 发布出口），未达标项登记风险并由 Lead 决策，不得在对外材料中宣称已达成。
- 测量工具：秒表/日志时间戳（启动、首字、退出）、Chrome DevTools Performance（帧率、长任务）、任务管理器/`Get-Process`（CPU、内存）、`netstat`（监听地址）、构建输出（体积）、Code Review + 静态检查（安全/红线）。

> 设计补充：基线仅给出部分硬约束（健康检查 250 ms/45 s、优雅退出 ≤5 s、崩溃重启 3 次与退避、批量 flush 50 ms/24 字符、Markdown 节流 80 ms），未给出冷启动、首字、帧率、内存等目标值；§4.1 数值为本文补充的可度量验收目标。

### 4.1 性能

| ID | 指标 | 目标值 | 测量方法 |
|---|---|---|---|
| NFR-PERF-01 | 冷启动到主窗口可交互 | ≤10 s（P95）；硬上限 45 s（健康检查超时后进入失败流程） | 进程启动日志时间戳 → 主窗口 `did-finish-load` + 可交互打点 |
| NFR-PERF-02 | 二次启动（已有实例 → 聚焦主窗口） | ≤2 s（P95） | 单实例锁获取 → 已有窗口聚焦完成 |
| NFR-PERF-03 | 后端就绪（spawn Java → health UP） | ≤15 s（P95）；硬上限 45 s | 主进程日志：spawn 时间 → 首次 health 200 |
| NFR-PERF-04 | 首字延迟（点击发送 → 首个 delta 渲染） | P50 ≤1.5 s；P95 ≤4 s（可访问供应商网络）；本地链路贡献 ≤500 ms（P95） | 前端打点 + 服务端日志 + SSE 首事件时间 |
| NFR-PERF-05 | 流式渲染流畅度 | ≥50 FPS；10,000 字符回答无单次 >200 ms 长任务；输入框响应 ≤100 ms | DevTools Performance 录制 + 长任务统计 |
| NFR-PERF-06 | 页面切换 / 历史检索 | 路由切换 ≤200 ms；搜索（1,000 会话 / 10,000 消息数据集）≤500 ms | 性能面板/日志打点 |
| NFR-PERF-07 | 资源占用与退出 | 空闲 5 分钟平均 CPU ≤3%；常驻内存（主进程+渲染+Java）≤800 MB；正常退出 ≤6 s（含优雅关闭 5 s 上限 + 强制兜底） | 任务管理器/`Get-Process` 采样；退出秒表 |
| NFR-PERF-08 | 安装包与安装后体积 | 安装包 ≤250 MB；安装后 ≤600 MB（设计目标，最终以 DEPLOYMENT.md 实测为准） | 构建产物 + 安装目录统计 |
| NFR-PERF-09 | 连续使用稳定性 | 连续 2 小时 / 100 轮问答无崩溃，RSS 增长 ≤15%，无句柄泄漏导致功能退化 | 稳定性脚本 + 资源采样 |

### 4.2 安全

| ID | 要求 | 验收方式 |
|---|---|---|
| NFR-SEC-01 | API Key 明文仅存在于用户输入、Java 进程内存、Windows Credential Manager；渲染进程/主进程/数据库/日志零明文 | 全局搜索 + 凭据管理器核验 + 日志脱敏检查 |
| NFR-SEC-02 | 凭据存储：CredMan（target `InterviewCopilot:ai-provider:<providerCode>`、用户名 `interview-copilot`、`CRED_TYPE_GENERIC`、`Persist=LOCAL_MACHINE`）；写入失败默认不保存，仅经用户明确确认后降级 DPAPI `%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin` 并在设置页持续明示降级状态（ADR-019） | 手工核验 + 降级场景测试 |
| NFR-SEC-03 | 本地令牌：32 字节随机、每启动轮换、常量时间比较（`MessageDigest.isEqual`）、不落盘、不写日志 | 代码审查 + 日志检索 + 重启令牌变化验证 |
| NFR-SEC-04 | 网络暴露面：仅绑定 `127.0.0.1`；除 `GET /health` 外所有 `/api/**` 强制 `X-ICP-Token` | `netstat` + 无令牌请求 401 验证 |
| NFR-SEC-05 | Web 安全：无 XSS（AI 输出经 DOMPurify）、无远程脚本/图片、外链二次确认、`will-navigate` 拦截非应用 origin | 安全用例（见 FR-016）+ CSP 响应头校验 |
| NFR-SEC-06 | Electron 加固：`contextIsolation:true`、`nodeIntegration:false`、`sandbox:true`、`webviewTag:false`、`webSecurity:true`；preload 仅暴露 §5 白名单；`setWindowOpenHandler` 一律 deny；禁用 `remote` | 配置审查 + IPC 暴露面清单 |
| NFR-SEC-07 | CSP（生产注入）：`default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; font-src 'self' data:; connect-src 'self' http://127.0.0.1:*; object-src 'none'; frame-src 'none'; base-uri 'none'` | 响应头抓取 + 页面功能回归 |
| NFR-SEC-08 | 日志脱敏：`sk-...`、`Bearer ...`、`x-api-key` 值掩码；默认不记录提示词/回答（`privacy.logPromptContent=false`） | 日志样本审查 |
| NFR-SEC-09 | 红线安全落地：无 `setContentProtection`、无截屏/OCR/进程注入/键鼠模拟、无窗口标题伪装、无进程隐藏 | 静态扫描 + 代码审查 + 运行观察 |
| NFR-SEC-10 | 供应链：提交 lock 文件、`npm ci` 安装、依赖版本显式/托管、不引入来源不明原生模块；安装包未签名需提示 SmartScreen 风险 | 依赖清单审查 + 构建复现 |
| NFR-SEC-11 | 无自动更新通道（V0.1 不做）；卸载默认保留用户数据并说明 | 安装包行为验证 + DEPLOYMENT.md 检查 |

### 4.3 可靠性与崩溃恢复

| ID | 要求 | 验收方式 |
|---|---|---|
| NFR-REL-01 | Java 异常退出 → 弹窗提示 + 最多 3 次自动重启（退避 2 s/5 s/10 s），仍失败提供"打开日志目录" | 故障注入（kill Java） |
| NFR-REL-02 | 已提交数据在进程崩溃后不丢（WAL）；断电场景受 `synchronous=NORMAL` 约束，须在 DEPLOYMENT.md 说明（ADR-014） | 崩溃测试 + 文档检查 |
| NFR-REL-03 | 正常退出后无残留 java 进程、无端口占用、无快捷键占用；强杀主进程后可正常重启 | `tasklist`/`netstat` 检查 |
| NFR-REL-04 | 启动失败（端口全占用/迁移失败/健康超时）日志必须落盘（`logs/main.log`、`logs/server.log` 或 `ICP_LOG_DIR`） | 故障注入 + 日志检查 |
| NFR-REL-05 | 迁移失败拒绝启动（`DB_MIGRATION_FAILED`），不得带损坏/半迁移数据运行 | 迁移失败用例 |
| NFR-REL-06 | 数据库忙返回 503 `COMMON_DB_BUSY` 并提示重试，不崩溃、不返回 500 | 并发写/锁注入 |
| NFR-REL-07 | 单实例：重复启动不产生第二个应用实例与第二个 Java 进程 | 连续启动验证 |
| NFR-REL-08 | 所有可预期失败（启动、网络、供应商、鉴权、迁移、凭据）都有中文提示 + 稳定错误码 + 可操作入口，不静默失败 | 错误场景遍历 |

### 4.4 隐私

| ID | 要求 |
|---|---|
| NFR-PRV-01 | 数据本地优先：会话/设置/模型配置/日志均在本机；V0.1 无账号、无云同步、无遥测/统计上报 |
| NFR-PRV-02 | 仅当用户发起 AI 请求时，问答内容才被发送至用户所选供应商；不向其他第三方发送 |
| NFR-PRV-03 | 默认不记录提示词/回答正文（`privacy.logPromptContent=false`）；`ai_call_log` 不存内容；错误日志脱敏 |
| NFR-PRV-04 | 用户可删除会话/清空消息；卸载默认保留数据（`deleteAppDataOnUninstall=false`）并在卸载页说明；彻底清除由用户手动删除数据目录 |
| NFR-PRV-05 | 不截屏、不 OCR、不读取剪贴板、不记录键盘、不监听其他应用（红线 R-03）；不采集设备指纹 |
| NFR-PRV-06 | 日志目录可由用户打开查看，日志内容已脱敏；不包含 Key、令牌、问题/回答正文（默认） |

### 4.5 兼容性

| ID | 要求 | 说明 |
|---|---|---|
| NFR-CMP-01 | 操作系统：Windows 10 21H2（10.0.19044）及以上、Windows 11（含基线实测 10.0.26300） | 当前开发机实测环境为 Windows 11；Windows 10 的兼容性验证列入 TEST-PLAN 兼容性矩阵，实测前不得宣称已在 Win10 验证通过 |
| NFR-CMP-02 | 架构：x64；不发布 x86/ARM64 | 与安装包 artifact arch 一致 |
| NFR-CMP-03 | DPI：系统缩放 100%–200%（含 125%/150%/175%）下窗口、文字、按钮无截断/错位/模糊 | 设计补充为可验收目标 |
| NFR-CMP-04 | 多显示器：主窗口/悬浮窗可跨屏使用；显示器拔插/分辨率变化后窗口不落在不可见区域 | 结合 FR-013 位置收敛 |
| NFR-CMP-05 | 最小分辨率 1024×680 可用；建议工作区 ≥1280×820（如 1440×900），1280×800 需最大化/缩放适配 | 与主窗口 1280×820（最小 1024×680）一致 |
| NFR-CMP-06 | 用户无需安装 Java/Node/Maven；离线可完成本地功能；AI 功能需网络 | 内置 JRE + Electron |
| NFR-CMP-07 | 系统凭据管理器写入失败时默认不保存并提示；仅经用户明确确认后降级 DPAPI，应用不阻塞启动，设置页持续明示降级状态（ADR-019） | 与 FR-010 一致 |
| NFR-CMP-08 | 卸载后重装：保留的数据可继续使用；升级（覆盖安装）不清空用户数据 | 安装/卸载/覆盖安装用例 |

### 4.6 可维护性

| ID | 要求 |
|---|---|
| NFR-MNT-01 | 依赖精确版本 + 提交 `package-lock.json`；`npm ci` 可复现；版本号 `0.1.0` 三处一致 |
| NFR-MNT-02 | `npm run lint` 与 TypeScript 类型检查 0 error；Prettier 统一格式；ESLint 9.39.5（ADR-016） |
| NFR-MNT-03 | 测试覆盖率门槛以 TEST-PLAN.md 定义为准（本文不重复设定数值，避免与测试文档冲突）；单测/E2E 可按根脚本执行 |
| NFR-MNT-04 | 分层清晰：Controller 不放 SQL，SQL 统一走 MyBatis Mapper；错误码集中定义，不散落字符串 |
| NFR-MNT-05 | 日志含 `traceId`，可贯穿前后端排查；关键路径（启动/退出/问答/迁移）有结构化日志 |
| NFR-MNT-06 | 文档完整：`docs/` 12 份交付文档 + 一致性报告；本文与基线标识一致；CHANGELOG.md 遵循 Keep a Changelog |
| NFR-MNT-07 | 不引入需 VS Build Tools 的 Node 原生模块；构建不依赖 pnpm；构建脚本幂等 |
| NFR-MNT-08 | 扩展点清晰：新增供应商只新增/扩展 Adapter；新增页面按 hash 路由与 view 约定接入 |

### 4.7 可访问性

| ID | 要求 |
|---|---|
| NFR-A11Y-01 | 核心路径可键盘完成：切换页面、发送问题、停止生成、复制答案、显示/隐藏悬浮窗 |
| NFR-A11Y-02 | 焦点可见、Tab 顺序合理；自定义标题栏按钮可获焦并可操作 |
| NFR-A11Y-03 | 正文文本对比度 ≥4.5:1，关键控件/边框 ≥3:1（浅色/深色主题均满足） |
| NFR-A11Y-04 | 快捷键可在设置页查看与修改；冲突与注册失败有文本提示（不只依赖颜色） |
| NFR-A11Y-05 | 错误/危险操作使用文字说明 + 二次确认，不使用仅颜色/仅图标表达关键状态 |
| NFR-A11Y-06 | 如实声明：V0.1 不含完整屏幕阅读器深度适配与 WCAG 认证，但保证上述可验收项 |

### 4.8 NFR 与测试的关系

非功能需求由 TEST-PLAN.md 的专项用例覆盖（启动性能、流式性能、安全用例、崩溃恢复、DPI 矩阵、安装卸载矩阵）；V0.1 发布前须形成实测记录并作为 §6.3 发布出口的一部分。未达标项按缺陷分级登记，P0 级未关闭不得发布。

---

## 5. 信息架构与页面清单

### 5.1 信息架构

```mermaid
graph TD
  APP["Interview Copilot 应用"] --> MAIN["主窗口 MainLayout"]
  APP --> FLOAT["悬浮窗 FloatingLayout"]
  MAIN --> QA["/ 问答 ChatView"]
  MAIN --> HIST["/history 历史 HistoryView"]
  MAIN --> PROV["/providers 供应商与模型 ProvidersView"]
  MAIN --> SET["/settings 设置 SettingsView"]
  MAIN --> ABOUT["/about 关于 AboutView"]
  FLOAT --> FV["/floating 悬浮问答 FloatingView"]
  QA --> QA1["会话列表 / 消息流 / 输入区 / 模型选择"]
  HIST --> H1["分页 / 搜索 / 置顶 / 归档 / 删除 / 清空"]
  PROV --> P1["供应商 CRUD / 连通性测试 / 模型同步 / Key 掩码 / 默认模型"]
  SET --> S1["主题 / 快捷键 / 悬浮窗透明度与置顶 / 隐私开关 / 数据目录与日志"]
  FV --> F1["快速提问 / 流式回答 / 复制 / 回主窗口"]
```

### 5.2 页面清单

| 页面 | 路由 | 所属窗口 | 布局 | 主要元素 | 空态/异常态 | 关联 FR |
|---|---|---|---|---|---|---|
| 问答 | `/` | 主窗口 | `MainLayout` | 会话列表、消息流、Markdown 区域、输入区、模型选择器、发送/停止按钮、复制按钮 | 无供应商引导；空会话欢迎语；流错误提示 + 重试 | FR-003、FR-011、FR-012、FR-016、FR-017 |
| 历史 | `/history` | 主窗口 | `MainLayout` | 搜索框、归档筛选、分页列表、置顶/改名/归档/删除操作、详情入口 | 无会话空态；搜索无结果；加载失败重试 | FR-015 |
| 供应商与模型 | `/providers` | 主窗口 | `MainLayout` | 供应商列表、Key 状态/掩码、协议与 Base URL、测试连通性、模型同步、模型列表与默认设置 | 无模型空态；同步失败错误码；CredMan 降级提示 | FR-009、FR-010 |
| 设置 | `/settings` | 主窗口 | `MainLayout` | 主题（`app.theme`）、快捷键列表与修改、悬浮窗透明度/置顶、隐私开关（`privacy.logPromptContent`）、数据目录/日志目录入口、托盘开关 | 快捷键冲突提示；凭据不可用提示 | FR-002、FR-010、FR-013、FR-014 |
| 关于 | `/about` | 主窗口 | `MainLayout` | 版本 `0.1.0`、产品名与 AI 辅助标识说明、授权与红线声明、开源/依赖信息入口、更新说明（无自动更新） | 无 | §2.1、§2.6、FR-018 |
| 悬浮问答 | `/floating` | 悬浮窗 | `FloatingLayout` | 模型/会话简要信息、输入区、流式回答、复制、回主窗口 | 无供应商提示；流错误提示；隐藏态不可见 | FR-013、FR-012、FR-017 |

### 5.3 主要用户旅程（首次使用 → 提问 → 沉淀）

```mermaid
flowchart TD
  S(["用户双击桌面快捷方式"]) --> A["单实例锁 / 解析数据目录 / 选端口 18765→18766–18774 / 生成令牌"]
  A --> B["spawn java.exe 并轮询 GET /api/v1/health（250 ms，超时 45 s）"]
  B --> C{"45 s 内就绪?"}
  C -- "否" --> C1["显示启动失败 + 打开日志目录 / 重试"]
  C -- "是" --> D["创建主窗口 1280×820，加载 / 问答页"]
  D --> E{"已配置可用供应商?"}
  E -- "否" --> F["进入 /providers 配置供应商与 API Key"]
  F --> G["写入 Windows CredMan（失败默认不保存，经用户确认才降级 DPAPI）"]
  G --> H["测试连通性 + 同步模型 + 设默认模型"]
  H --> I["回到 / 输入问题并发送"]
  E -- "是" --> I
  I --> J["POST /api/v1/chat/completions → SSE 流式渲染"]
  J --> K{"用户下一步"}
  K -- "复制答案" --> L["icp:clipboard:write-text"]
  K -- "查看/管理历史" --> M["/history 搜索/置顶/归档/删除"]
  K -- "呼出悬浮窗" --> N["CommandOrControl+Shift+Space → /floating"]
  K -- "退出" --> O["POST /api/v1/admin/shutdown → 等待 ≤5 s → taskkill 兜底"]
```

### 5.4 导航与窗口规则

1. 主窗口单实例，固定使用 hash 路由；悬浮窗是独立 BrowserWindow，加载 `/floating`，与主窗口共享后端会话数据。
2. 主窗口与悬浮窗之间的切换通过主进程 IPC（`icp:window:toggle-floating`、`icp:window:open-main`）完成，不通过 URL 跳转。
3. 所有页面共用统一错误提示组件与 `shared` 错误码文案表；错误展示包含"供应商/错误码/重试"三要素（流错误场景）。
4. 破坏性操作（删除会话、清空消息、删除供应商）必须有二次确认；确认文案说明影响范围（如"将删除该会话下的全部消息"）。
5. 托盘菜单：显示主窗口 / 显示悬浮窗 / 退出（`tray.enabled=true` 默认生效）；托盘不提供隐藏使用的"幽灵入口"。

---

## 6. 版本范围与里程碑

### 6.1 V0.1 范围

**范围内（必须交付）**：FR-001–FR-018 全部 18 项能力；配套支撑能力（系统托盘、主题、统一错误提示、空态/加载态、日志查看入口、用户使用说明与 CHANGELOG）；面向 Windows 11 x64 与 Windows 10 21H2+ 的安装包（Windows 10 为兼容目标，硬件实测覆盖要求见 §6.3 G8）；12 份交付文档与一致性报告。

**范围外（V0.1 非目标，基线 §0 硬约束）**：AI 模拟面试流程、知识库 RAG、笔试专项、云同步、账号体系、多语言 UI、macOS/Linux、自动更新、代码签名。上述排期以 TASK-PLAN.md 后续修订为准（本文 §6.4 只给方向，不承诺任务号/日期）。

### 6.2 Sprint 0–4 里程碑

任务范围与依赖以 [`TASK-PLAN.md`](./TASK-PLAN.md) 为准（TASK-001–TASK-064；字段：任务 ID、名称、需求描述、技术实现、前置依赖、修改文件、验收标准、测试用例、当前状态）。

| 里程碑 | Sprint | 任务范围 | 目标 | 出口标准 |
|---|---|---|---|---|
| M0 工程与骨架 | Sprint 0 | TASK-001 → TASK-014 | 仓库/环境/后端骨架/Flyway/Electron 骨架/托管 Java/打包骨架/冒烟 | 安装 → 启动 → 健康 → 迁移 → 退出全链路跑通；`/api/v1/health` 200 |
| M1 服务与模型 | Sprint 1 | TASK-015 → TASK-028 | 凭据管理、供应商与模型 CRUD、AI 适配器 + 测试桩、SSE 服务端、设置/提示词 | 三协议模拟上游流式通过；CredMan 写入/读取/删除通过；SSE 服务端可被测试客户端消费 |
| M2 问答闭环 | Sprint 2 | TASK-029 → TASK-042 | 问答 UI、Markdown/复制、历史会话、错误处理、单测/E2E 覆盖 | 提问→流式→复制→历史全链路通过；错误码映射用例通过；前后端测试可执行 |
| M3 桌面体验 | Sprint 3 | TASK-043 → TASK-056 | 悬浮窗、快捷键、托盘、主题、供应商 UI、性能与体验优化 | 悬浮窗/快捷键/托盘验收通过；性能目标形成实测记录 |
| M4 V0.1 发布 | Sprint 4 | TASK-057 → TASK-064 | 打包与安装验证、测试收口、文档更新、CHANGELOG、用户使用说明、V0.1 验收 | §6.3 发布出口全部满足，安装包可交付 |

> 设计补充：基线未给出各 Sprint 的日历周期与人力投入；本文只约定里程碑与出口标准，实际排期（含每任务预估 0.5d–1.5d）以 TASK-PLAN.md 为准。

### 6.3 V0.1 发布出口标准（Release Gate）

- **G1 功能**：FR-001–FR-018 中 P0 项全部验收通过；P1 项（FR-013/FR-014/FR-017）完成，或经 Lead 书面批准削减范围并在 CHANGELOG.md 与发布说明登记。
- **G2 冒烟**：基线 §11 验收冒烟全通过：安装 → 启动 → 主窗口显示 → `/health` UP → DB 迁移成功 → 配置供应商 Key → 提问流式回答 → 复制 → 历史持久化 → 悬浮窗/快捷键 → 退出无残留进程 → 卸载保留数据。
- **G3 非功能**：§4 中可度量目标形成实测记录（允许存在经 Lead 批准的已知偏差并登记风险），启动/流式/退出/安装体积有数据支撑。
- **G4 安全与红线**：§4.2 全部验收项通过；红线 R-01–R-06 静态扫描 + 人工审查无违规；密钥零明文核验通过。
- **G5 文档**：`docs/` 12 份文档完成且通过一致性检查（基线 §15），本文与 API.md/SECURITY.md/TASK-PLAN.md 的标识一致。
- **G6 缺陷**：无未关闭的 P0/P1 级缺陷；已知问题记录在发布说明。
- **G7 交付物**：`InterviewCopilot-0.1.0-x64-setup.exe` 安装包、CHANGELOG.md、用户使用说明、12 份文档；版本号三处一致。
- **G8 环境覆盖**：至少在 Windows 11（当前开发机实测环境）完成安装冒烟；Windows 10 的兼容性验证列入 TEST-PLAN 兼容性矩阵，在完成实测前不得宣称已在 Win10 验证通过。

### 6.4 V0.2+ 路线图

> 设计补充：基线 §0 列出 V0.1 非目标与"排期见 TASK-PLAN.md"，但 TASK-PLAN.md 当前只覆盖 TASK-001–TASK-064（V0.1）；以下版本划分、依赖关系与准入条件是本文对路线图方向的补充，**不承诺具体日期或任务号**，正式排期以 TASK-PLAN.md 后续修订为准。

| 版本 | 能力 | 基线预留 | 为何不在 V0.1 | 准入条件 |
|---|---|---|---|---|
| V0.2 | AI 模拟面试（多轮提问、追问、点评/评分） | `MOCK_INTERVIEWER`（scene=MOCK_INTERVIEW）、`V4__mock_interview.sql`（mock_interview / interview_round / interview_question / answer_evaluation，规划中）、`/interviews/**`（规划中） | 需多轮状态机、题库与评分设计，工作量与风险超出 V0.1 聚焦的单轮问答链路（ADR-015） | V0.1 问答/SSE/历史稳定；完成评分口径与合规评审 |
| V0.3 | 个人面试知识库 RAG | `V3__knowledge_base.sql`（knowledge_document / knowledge_chunk，规划中）、`/knowledge/**`（规划中） | 需文档解析、切分、检索与隐私评审；本机无 VS Build Tools 限制本地 embedding 方案选型 | V0.1 数据层稳定；检索方案与隐私影响评估通过 |
| V0.3 | AI 笔试训练（题库、计时、判题讲解） | `WRITTEN_TEST_TUTOR`（scene=WRITTEN_TEST）、`/written-tests/**`（规划中） | 需题型/计时/判题与内容合规设计；V0.1 不抓取在线笔试页面（红线 R-03） | V0.2 模拟面试能力与内容审核机制就绪 |
| V0.2+ | 自动更新 | 无（V0.1 不做） | 需签名、发布通道、灰度与回滚机制；V0.1 安装包未签名（ADR-011） | 取得代码签名证书并完成发布工程 |
| V0.2+ | 云同步 / 账号体系 | 无 | 涉及账号基础设施、隐私合规与服务器成本；与"本地优先"定位需重新评审 | 隐私影响评估与合规方案通过 |
| V0.2+ | 统计（`/stats/**`） | 规划中（V0.1 不实现） | 依赖长期数据积累与隐私边界定义 | 有足够本地数据且明确不上传 |
| V0.3+ | 代码签名 | 无 | 证书成本与发布工程，V0.1 明确不签名（ADR-011） | 采购证书并完成签名流水线 |
| V0.3+ | macOS / Linux | 无 | 平台适配与打包工程量大，V0.1 聚焦 Windows | Windows 版本稳定后单独立项 |
| V0.3+ | 多语言 UI | `app.language=zh-CN` | V0.1 仅中文；i18n 框架与文案工作量 | 完成文案与布局复测 |

**路线图原则**：V0.2+ 的任何功能仍受 §2.6 产品红线约束；不得以"新版本能力"为名引入隐藏使用、规避监考、OCR 窃题、进程注入等能力；上述路线图不构成对用户的交付承诺。

### 6.5 V0.1 明确不做（复述基线 §0）

1. AI 模拟面试流程（仅保留提示词种子与 V0.2 规划表结构）。
2. 知识库 RAG（V0.1 只做本地历史沉淀）。
3. 笔试专项（题库/计时/判题）。
4. 云同步、账号体系。
5. 多语言 UI（仅 `zh-CN`）。
6. macOS / Linux。
7. 自动更新。
8. 代码签名。

---

## 7. 产品风险与合规

### 7.1 风险登记

| ID | 风险 | 类别 | 概率 | 影响 | 应对措施 | 关联 |
|---|---|---|---|---|---|---|
| R-01 | 用户未获授权使用实时辅助，引发合规/声誉事件 | 合规 | 中 | 高 | 授权声明前置（§2.1）；常显 AI 标识；红线不做隐藏能力；用户说明与关于页声明；不宣传"作弊"卖点 | §2.6、SECURITY.md |
| R-02 | 上游供应商 API/协议变更导致适配器失效 | 技术 | 中 | 高 | 适配器隔离；错误码稳定；TEST-PLAN 模拟上游用例；发布前真实端点冒烟（若可用） | FR-008、AI-INTEGRATION.md |
| R-03 | 未签名安装包触发 SmartScreen/杀软误报 | 交付 | 高 | 中 | DEPLOYMENT.md 明示风险与校验方式；不宣称已签名；提供 SHA256 校验（发布说明） | ADR-011、FR-018 |
| R-04 | `jlink` 裁剪 JRE 缺模块导致启动失败 | 交付 | 中 | 高 | TASK-012 用内置 java 启动 jar + `/health` 验证；失败回退完整 JRE 并记录 | ADR-010、FR-018 |
| R-05 | SQLite 单写者导致并发写入 `SQLITE_BUSY` | 技术 | 中 | 中 | Hikari `maximum-pool-size=1`；`busy_timeout=5000`；忙时 503 `COMMON_DB_BUSY` 提示重试 | ADR-009/014、FR-005 |
| R-06 | 长会话上下文超限或截断影响回答质量 | 产品 | 中 | 中 | 上下文字符预算截断 + 日志；`AI_PROVIDER_CONTEXT_TOO_LONG` 明确提示；不做静默超限 | FR-008、FR-011 |
| R-07 | 全局快捷键被其他软件占用 | 体验 | 中 | 低 | 冲突检测与设置页提示；可改键；退出释放 | FR-014 |
| R-08 | DPI 100%–200% 下界面错位/截断 | 体验 | 中 | 中 | 响应式布局；DPI 矩阵测试；最小窗口约束 | §4.5、TEST-PLAN |
| R-09 | 本机工具链限制（无 VS Build Tools、无 pnpm）导致构建失败 | 工程 | 低 | 中 | 禁原生模块；npm workspaces（ADR-001）；check-env 脚本前置检查 | §1、ADR-001/002/003 |
| R-10 | 64 个任务、5 个 Sprint 的排期压力导致范围蔓延 | 项目 | 中 | 高 | 严格 V0.1 范围（本文 §6.1、§6.5）；P1 降级须 Lead 书面批准；不做非目标 | TASK-PLAN.md |
| R-11 | 隐私泄露（日志/数据库/网络请求带敏感内容） | 隐私 | 低 | 高 | 默认不记录内容；`ai_call_log` 无内容；日志脱敏；密钥零明文；安全验收 | §4.2、§4.4、SECURITY.md |
| R-12 | AI 输出错误/过时误导用户 | 产品 | 高 | 中 | 关于页与用户说明声明"AI 输出仅供参考"；不做结果承诺；错误可追溯（错误码/traceId） | §2.7、§7.2 |
| R-13 | 迁移失败/升级损坏本地数据 | 可靠性 | 低 | 高 | Flyway 校验 + 迁移失败拒启；升级前提醒备份；DEPLOYMENT.md 迁移说明 | FR-006、NFR-REL-05 |
| R-14 | Windows 凭据管理器在受限环境不可用 | 兼容 | 低 | 中 | DPAPI 降级需用户明确确认 + 设置页持续明示；不阻塞启动；不落明文（ADR-019） | FR-010、NFR-CMP-07 |

### 7.2 合规声明

1. **授权优先**：使用本产品进行实时面试/考试相关活动前，用户须获得面试方/考试方明确授权（§2.1）；未获授权不得使用实时辅助。
2. **永久红线**：产品不提供、不设计、不实现任何隐藏 AI 使用、规避监考、对抗录屏、OCR 窃题、进程注入、键鼠模拟、阅后即焚类能力（§2.6）；红线优先于任何功能需求与商业诉求。
3. **透明可见**：应用窗口常显产品名与"AI 辅助"标识；用户可随时显示/隐藏悬浮窗；不隐藏进程、不伪装标题/图标。
4. **数据本地**：V0.1 数据保存在本机；除用户主动发起的 AI 请求外不外发；无账号、无云同步、无遥测。
5. **第三方条款**：用户使用 OpenAI/DeepSeek/Anthropic/Google Gemini 等供应商时，须同时遵守对应供应商的服务条款与隐私政策；AI 请求内容会发送给所选供应商。
6. **用户责任**：用户自行确保使用场景合法合规、内容不侵权、不将产品用于代考/欺诈/冒充；因违规使用产生的后果由用户承担。
7. **输出免责**：AI 输出可能存在错误、过时或不完整；用户须自行核验，不得将输出直接作为事实依据或对外承诺。
8. **证书与合规文件**：V0.1 安装包未签名（ADR-011）；不宣称已通过任何安全认证/兼容认证；Win10 兼容性按 TEST-PLAN 覆盖结果如实说明。

### 7.3 成功指标

V0.1 无遥测上报，指标通过 CI 记录、内测与可用性测试、本地日志（经用户同意导出）度量：

| 维度 | 指标 | 目标 | 度量方式 |
|---|---|---|---|
| 功能 | P0 需求验收通过率 | 100% | TEST-PLAN 执行记录 |
| 功能 | P1 需求完成率 | 100%（或经批准的削减已登记） | 发布检查单 |
| 质量 | 未关闭 P0/P1 缺陷 | 0 | 缺陷跟踪 |
| 质量 | 崩溃自由会话率（内测样本） | ≥99.5% | 内测 + 日志统计 |
| 质量 | 安装成功率（内测 N≥10，Win11） | ≥95% | 内测记录 |
| 性能 | NFR-PERF-01/03/04/05 达标 | 达标率 100%，偏差已登记 | 性能实测记录 |
| 体验 | 首次配置到成功提问（可用性测试 N≥5） | ≥90% 用户 ≤3 分钟完成 | 可用性测试观察 + 计时 |
| 体验 | 核心任务完成率（提问/复制/历史/悬浮窗） | ≥90% | 可用性测试 |
| 合规 | 红线审查通过率 | 100% | 静态扫描 + 人工审查报告 |
| 合规 | 授权与红线声明覆盖场景 | 100%（4 个场景全覆盖） | 文档/UI 检查 |
| 交付 | 12 份文档一致性检查 | 全部通过 | 基线 §15 一致性报告 |
| 交付 | 版本号三处一致 + 冒烟通过 | 100% | 发布检查单 |

---

## 8. 附录

### 8.1 术语表

| 术语 | 说明 |
|---|---|
| FR | Functional Requirement，功能需求；本文 FR-001–FR-018 |
| NFR | Non-Functional Requirement，非功能需求；本文 NFR-* |
| P0 / P1 | 优先级：P0 发布阻断项；P1 V0.1 计划交付项（见 §3.0 设计补充） |
| Provider（供应商） | AI 服务提供方，对应 `ai_provider` 表与 5 个内置 code：`openai`/`deepseek`/`anthropic`/`gemini`/`openai-compatible` |
| Model（模型） | 供应商下的具体模型，对应 `ai_model` 表，`model_key` 唯一 |
| Protocol（协议） | `OPENAI_COMPATIBLE`、`ANTHROPIC`、`GEMINI` 三种上游协议 |
| Adapter（适配器） | `AiProtocolAdapter`，把三种协议归一化为统一流式事件 |
| SSE | Server-Sent Events，服务端推送事件；本文问答流式协议（`start/delta/reasoning/usage/done/error`） |
| TTFT | Time To First Token，首字延迟（本文 NFR-PERF-04） |
| CredMan | Windows Credential Manager，Windows 凭据管理器 |
| DPAPI | Windows 数据保护 API（`CryptProtectData`），用户级加密；CredMan 写入失败且经用户明确确认后的降级存储（ADR-019） |
| JRE / jlink | Java 运行时 / JDK 自带的裁剪工具；V0.1 内置裁剪运行时 |
| Flyway | 数据库迁移工具；V0.1 使用 Boot 托管的 11.7.2，迁移文件 `V1__init_schema.sql`、`V2__seed_providers_and_prompts.sql` |
| WAL | SQLite Write-Ahead Logging，提升读写并发与崩溃安全（`journal_mode=WAL`） |
| Hikari | HikariCP 连接池；SQLite 下 `maximum-pool-size=1` |
| IPC | Electron 进程间通信；本文 `icp:*` 通道，经 preload 白名单暴露 |
| CSP | Content Security Policy，内容安全策略；生产由主进程注入响应头 |
| hash 路由 | URL `#` 片段路由；`file://` 下必须使用，避免刷新 404 |
| Smoke（冒烟） | 最小端到端验收路径（基线 §11 清单） |
| SmartScreen | Windows 对未签名/低信誉程序的提示机制；V0.1 未签名属预期 |
| ADR | Architecture Decision Record，决策记录；见基线 §14 |
| 授权声明 | "使用前须获得面试方/考试方明确授权"及配套红线声明（§2.1、§2.6） |

### 8.2 文档引用关系

| 文档 | 引用方向 | 本文对应位置 |
|---|---|---|
| `_design-baseline.md` | 本文引用基线 §0–§15；基线 §13 规定本文必须覆盖的内容 | 全文；冲突处理见文档头 |
| `TASK-PLAN.md` | 本文 §6 引用 Sprint 0–4 与 TASK-001–TASK-064 任务范围；TASK-PLAN 引用本文 FR 编号与验收标准 | §3.19、§6.2 |
| `ARCHITECTURE.md` | 本文功能需求的技术落地；架构文档需说明模块边界与数据流 | FR-001–FR-018 |
| `DATABASE.md` | 本文 FR-005/FR-006 的 DDL、字段字典、迁移策略 | §3.5、§3.6 |
| `ER-DIAGRAM.md` | 本文 FR-005 的实体关系；V3/V4 规划实体以虚线标注 | §3.5、§6.4 |
| `API.md` | 本文 FR-004/FR-009/FR-011/FR-012 的端点、SSE 协议、错误码 | §3.4、§3.9、§3.11、§3.12 |
| `AI-INTEGRATION.md` | 本文 FR-008/FR-011 的适配器接口、三种协议细节、提示词模板全文 | §3.8、§3.11 |
| `ELECTRON.md` | 本文 FR-002/FR-003/FR-007/FR-013/FR-014 的进程、IPC、窗口、快捷键 | §3.2、§3.3、§3.7、§3.13、§3.14 |
| `SECURITY.md` | 本文 §2.6/§4.2/§4.4 的威胁模型、密钥生命周期、红线落地 | §2.6、§4.2、§4.4 |
| `DEVELOPMENT.md` | 本文 FR-001 的环境要求、目录与命令 | §3.1 |
| `TEST-PLAN.md` | 本文全部验收标准的测试用例（UT/IT/E2E-xxx）与覆盖率门槛 | §3、§4、§6.3 |
| `DEPLOYMENT.md` | 本文 FR-018/§4.5 的构建流水线、安装包、卸载与故障排查 | §3.18、§6.3 |
| `CHANGELOG.md` | 记录 V0.1 变更与 P1 范围调整（如有） | §3.0、§6.3 |

### 8.3 设计补充索引

本文所有 `> 设计补充：` 标注汇总如下；均为基线未覆盖的交互/度量细节，不改变基线的端口、路径、版本、表、API、错误码、IPC、环境变量与任务 ID 契约：

| 序号 | 位置 | 补充内容 | 影响面 |
|---|---|---|---|
| 1 | §1.2 | 目标用户画像 A–D 及痛点/成功体验 | 需求优先级与文案 |
| 2 | §1.4 / §4.5 | Win10 21H2+、DPI 100%–200%、x64 兼容目标；内存建议 | 兼容性测试范围 |
| 3 | §2.1 | 授权提示条/关于页/用户说明的展示位置（不新增持久化设置键） | UI 文案 |
| 4 | §3.0 | P0/P1 优先级定义与 P1 降级审批规则 | 发布管理 |
| 5 | §3.2 | 主窗口关闭 = 退出应用；托盘菜单三项；不实现"关闭到托盘" | 窗口交互 |
| 6 | §3.9 | 模型同步：不物理删除、不自动禁用/启用、保留用户手工覆盖 | 模型同步语义 |
| 7 | §3.11 | 空问题禁止提交；无可用供应商时引导配置 | 问答页交互 |
| 8 | §3.13 | 多显示器/分辨率变化后悬浮窗位置收敛规则 | 窗口几何 |
| 9 | §3.14 | `quick_send` 行为定义（可见则聚焦发送；不可见则显示并聚焦、不自动发送空内容） | 快捷键行为 |
| 10 | §3.15 | 历史列表排序：置顶优先 + `last_message_at` 倒序 | 列表展示 |
| 11 | §4.1 | 冷启动/首字/帧率/内存/体积等可度量目标值 | 非功能验收 |
| 12 | §6.2 | 里程碑无日历周期，排期以 TASK-PLAN.md 为准 | 项目管理 |
| 13 | §6.4 | V0.2+ 路线图版本划分、依赖与准入条件（不承诺日期/任务号） | 路线图 |

### 8.4 PRD 相关一致性核对点（对应基线 §15）

1. 端口 18765（回退 18766–18774）、`/api/v1`、`X-ICP-Token`、`ICP_*` 环境变量：本文 §3.4、§3.7、§3.12 与基线和 API.md/ELECTRON.md 一致。
2. 错误码：本文仅使用基线 §7.4 已登记枚举（如 `SECURITY_UNAUTHORIZED`、`AI_PROVIDER_TIMEOUT`、`COMMON_DB_BUSY`、`CONFIG_KEY_UNAVAILABLE`、`DB_MIGRATION_FAILED`），无新增未登记项。
3. SSE 事件名与字段：`start/delta/reasoning/usage/done/error` 及 `finishReason` 在 §3.8、§3.12 与 API.md 一致。
4. IPC 通道：`icp:clipboard:write-text`、`icp:window:toggle-floating`、`icp:shortcut:list/update`、`icp:event:shortcut-triggered` 等与 §5 基线一致。
5. 供应商 code/protocol/base_url：§3.9 与基线 §6.2、AI-INTEGRATION.md、API.md 一致。
6. 路径与产物：`%APPDATA%\InterviewCopilot`、`data/interview-copilot.db`、`InterviewCopilot-${version}-${arch}-setup.${ext}` 与基线和 DEPLOYMENT.md 一致。
7. 产品红线：§2.6 与 SECURITY.md/ELECTRON.md/ARCHITECTURE.md 表述一致，且全文无违规功能描述。
8. 任务与 Sprint：§3.19、§6.2 的 TASK 范围与 TASK-PLAN.md、TEST-PLAN.md 一致；Sprint 0 = TASK-001–TASK-014。

---

## 验收自检清单

### A. 文档形式

- [ ] 文件为 `docs/PRD.md`，且仅创建/修改该文件（未创建/修改其他文档、无代码与测试文件）。
- [ ] 行数 ≥450（`(Get-Content docs/PRD.md).Count` 实测）。
- [ ] 文档头含版本 v0.1（评审稿）、日期 2026-11-30、关联文档链接。
- [ ] 中文、专业、可执行；含 mermaid 图（§5.1、§5.3）；含 `> 设计补充：` 标注与 §8.3 汇总索引。
- [ ] 文末含本"验收自检清单"。

### B. 内容完整性

- [ ] §1 产品概述：定位、目标用户画像（校招/社招求职者、笔试训练者）、核心价值、首发平台与系统要求。
- [ ] §2 使用场景与授权声明：S1 AI 模拟面试、S2 面试方明确允许时的实时辅助、S3 AI 笔试训练、S4 个人面试知识库；含"使用前须获得面试方/考试方明确授权"。
- [ ] §2.6 产品红线逐条列出（隐藏使用、规避监考、欺诈考官、阅后即焚、进程/标题伪装、未授权作弊）。
- [ ] §3 功能需求 FR-001–FR-018 共 18 项，每项含描述、用户故事、交互流程、边界、验收标准、优先级（P0/P1）。
- [ ] §4 非功能需求覆盖性能、安全、可靠性与崩溃恢复、隐私、兼容性（Win10 21H2+/Win11、DPI 100–200%、x64）、可维护性、可访问性，并给出可度量目标值。
- [ ] §5 信息架构与页面清单：主窗口/悬浮窗/设置/供应商管理/历史/关于；mermaid 用户旅程。
- [ ] §6 V0.1 范围与里程碑（Sprint 0–4，引用 TASK-PLAN 任务范围）、V0.2+ 路线图及"为何不在 V0.1"。
- [ ] §7 产品风险与合规声明、成功指标；§8 术语表与文档引用关系。

### C. 基线一致性（逐字核验）

- [ ] 端口：`18765`、回退 `18766–18774`；数据目录 `%APPDATA%\InterviewCopilot`；数据库文件 `data/interview-copilot.db`。
- [ ] 环境变量：`ICP_DATA_DIR`、`ICP_PORT`、`ICP_LOCAL_TOKEN`、`ICP_LOG_DIR`、`ICP_ENV`。
- [ ] 鉴权头 `X-ICP-Token`；健康检查 `GET /api/v1/health`（250 ms / 45 s）；优雅退出 `POST /api/v1/admin/shutdown` + ≤5 s + `taskkill /PID <pid> /T /F`；崩溃重启 3 次（2 s/5 s/10 s）。
- [ ] SSE：`POST /api/v1/chat/completions`、事件 `start/delta/reasoning/usage/done/error`、心跳 `: ping` 15 s、`finishReason` 四值、批量 flush 50 ms/24 字符、Markdown 节流 80 ms。
- [ ] 表名：`app_setting`、`ai_provider`、`ai_model`、`prompt_template`、`chat_session`、`chat_message`、`ai_call_log`；迁移 `V1__init_schema.sql`、`V2__seed_providers_and_prompts.sql`；规划 `V3__knowledge_base.sql`、`V4__mock_interview.sql`（V0.1 不创建）。
- [ ] 供应商：`openai`、`deepseek`、`anthropic`、`gemini`、`openai-compatible` 及 protocol/base_url 逐字一致；提示词 `QA_DEFAULT`、`MOCK_INTERVIEWER`、`WRITTEN_TEST_TUTOR`。
- [ ] 窗口与快捷键：主窗口 1280×820（最小 1024×680）；悬浮窗 520×420（380×260–900×720）、透明度 0.6–1.0、默认 0.92；`CommandOrControl+Shift+Space`、`CommandOrControl+Shift+Enter`。
- [ ] 版本/产物：产品版本 `0.1.0`；`appId=com.interviewcopilot.desktop`；`productName=Interview Copilot`；`artifactName=InterviewCopilot-${version}-${arch}-setup.${ext}`。
- [ ] 任务：Sprint 0 = TASK-001–TASK-014，Sprint 1 = TASK-015–028，Sprint 2 = TASK-029–042，Sprint 3 = TASK-043–056，Sprint 4 = TASK-057–064。
- [ ] 错误码均为基线 §7.4 已登记项，无新增未登记错误码。

### D. 红线与合规

- [ ] 全文无"隐藏窗口/隐藏进程/规避监考/对抗录屏/OCR 窃题/进程注入/键鼠模拟/阅后即焚"等违规功能描述；仅以"禁止"形式出现。
- [ ] 明确不启用 `setContentProtection`；窗口常显产品名与"AI 辅助"标识；悬浮窗无"幽灵模式"。
- [ ] 授权声明、用户责任、输出免责、第三方供应商条款、未签名安装包风险均有表述。

### E. 禁止事项与真实性

- [ ] 未虚构已完成的开发/测试结果（全文以"须/目标/验收时"表述，未宣称已开发/已测试通过）。
- [ ] 未与基线冲突；未擅自升级/替换技术栈；未新增基线未登记的表/接口/错误码/配置键。
- [ ] 未创建/修改 `docs/PRD.md` 以外的文件；未执行构建与测试。

### F. 交叉引用

- [ ] §8.2 覆盖 12 份交付文档与基线；关联文档链接均为 `docs/` 下相对路径。
- [ ] §3.19 需求追溯矩阵覆盖 FR-001–FR-018，映射到基线章节、Sprint/TASK 范围与关联文档。



