# 数据组文档审查报告（重跑）

- 审查对象：`docs/DATABASE.md`（1413 行）、`docs/ER-DIAGRAM.md`（739 行）、`docs/API.md`（3069 行）
- 事实来源：`docs/_design-baseline.md` §6（L239–273）、§7（L277–392）、§15（L542–555）
- 审查方式：grep 定位 `CREATE TABLE` / `V1__` / `V2__` / `PRAGMA` / 错误码 / `event:` / `POST /` / `GET /` 后精读对应段落；表列、端点、错误码、种子用脚本逐项比对；V1/V2 SQL 在 SQLite 3.53.1 内存库实际执行验证
- 未修改任何被审文档

## 结论：FAIL

基线硬约束（7 表、V1 列名、V2 种子、运行参数、Flyway、26 端点、22 错误码、SSE 六事件、camelCase、ER 外键）**全部符合基线**；未发现 P0。FAIL 原因是 2 项跨文档 P1 矛盾（供应商删除顺序、会话标题长度上限）必须先修复统一。

## 问题表

| 编号 | 级别 | 文件:行号 | 问题 | 基线依据 | 修复建议 |
|---|---|---|---|---|---|
| C-01 | P1 | `docs/API.md:1083-1084` | 供应商删除顺序与数据库/ER 文档**相反**：API 设计补充写“先删库记录、再删凭据”；DATABASE L828 规定“先调用 CredMan 删除凭据 → 再删除 DB 行（级联模型）→ 提交；凭据删除失败返回 `CONFIG_CREDENTIAL_DELETE_FAILED` 并回滚 DB”，ER L643 亦写“删除链路不得逆序（先凭据后 DB）”。三文档契约冲突，实现方无从遵循 | 基线 §7.1（L298）仅要求“删除并清理凭据”，未定顺序；但 DATABASE §6.2（L828）与 ER §8（L643）已明确顺序，API 与之矛盾 | 以 DATABASE §6.2 为准：把 API §5.3.5 备注改为“先删 CredMan 凭据 → 再删 DB 记录（级联模型）→ 提交；凭据删除失败则整单失败/回滚，返回 `CONFIG_CREDENTIAL_DELETE_FAILED`”，并同步 L1076 触发条件描述 |
| C-02 | P1 | `docs/DATABASE.md:560`；`docs/API.md:1562`、`docs/API.md:1736` | `chat_session.title` 长度上限跨文档不一致：DATABASE 数据字典写“1–200 字符”；API 创建写“最长 100 字符”、PATCH 写“1–100 字符”。后端校验与 API 契约会互相打脸 | 基线 §6.1（L249）仅规定 `title TEXT NOT NULL`，未定长度；此为 DATABASE 与 API 的契约冲突（违反基线 §15 跨文档一致性要求） | 统一为一个值：建议 100 字符（API 两处已为 100，且与“问题前 30 字”自动标题兼容），同步修改 `docs/DATABASE.md:560`，并在 DATABASE 数据字典注明“与 API 契约一致” |
| C-03 | P2 | `docs/API.md:2036` | 错误码语义误用：把 `CONFIG_CREDENTIAL_WRITE_FAILED` 的触发条件写成“自动建会话时**凭据读取**异常”；该码定义是 CredMan/DPAPI **写入**失败，读取失败应走 `CONFIG_KEY_UNAVAILABLE`（L2035 已列） | 基线 §7.4（L388）：`CONFIG_CREDENTIAL_WRITE_FAILED` = CredMan/DPAPI 写入失败；L387：`CONFIG_KEY_UNAVAILABLE` = 凭据缺失 | 删除该行（读取失败已由 `CONFIG_KEY_UNAVAILABLE` 覆盖），或改为“凭据写入失败”并限定在创建/更新供应商场景 |
| C-04 | P2 | `docs/API.md:30` | 悬空交叉引用：写“见 §2.6 与**附录 B**”，但全文只有 §10“附录 A.1–A.10”和“附录 C：设计补充索引”，不存在附录 B | 文档内一致性（基线 §15 文档质量要求） | 改为“§2.6 与 §10 附录 A”，或删除括号内附录引用 |
| C-05 | P2 | `docs/DATABASE.md:455`、`docs/DATABASE.md:473`；`docs/API.md:914`、`docs/API.md:965`、`docs/API.md:1021` | `key_hint`/`keyHint` 格式未统一：DATABASE 写“形如 `sk-...f3a9` 或 `...f3a9`”；API 所有示例为密钥末 4 位裸串（`"1234"`、`"a1b2"`、`"5678"`）。UI 掩码展示/存储格式会产生歧义 | 基线 §9.1（L428）：“GET 接口仅返回 `hasCredential` 与 `keyHint`（末 4 位）”；基线 §6.1（L246）`key_hint TEXT`（未定格式） | 统一为“仅末 4 位字符，如 `f3a9`”（与基线 §9.1 一致），修改 DATABASE L455/L473，API 附录 A.1 与 §2.6 补一句格式说明 |

## 核对表（A–E）

| 项 | 结果 | 证据与说明 |
|---|---|---|
| A. 表/列/种子 | 通过 | ① DATABASE §2.2 L71–81 列 7 张业务表；ER L73–174 含 `APP_SETTING`/`AI_PROVIDER`/`AI_MODEL`/`PROMPT_TEMPLATE`/`CHAT_SESSION`/`CHAT_MESSAGE`/`AI_CALL_LOG` 7 实体，均存在。② V1 DDL L167–279 与基线 §6.1 L245–251 逐列比对：7 表列名、顺序全部一致（脚本比对 82 列，0 差异）；抽查关键列：app_setting `setting_key/setting_value/updated_at`、ai_provider `protocol/base_url/credential_ref/key_hint/enabled`、ai_model `supports_stream/default_temperature/is_default`、prompt_template `scene/variables/is_builtin`、chat_session `message_count/last_message_at`、chat_message `seq/status/reasoning_content`、ai_call_log `request_id/usage_estimated/total_tokens`，全部一致。③ V2 L308–313 含 5 供应商，code/name/protocol/base_url 与基线 §6.2 L257–264 逐字一致（含 `openai-compatible` 空串 base_url）；L316–379 含 3 提示词 `QA_DEFAULT`/`MOCK_INTERVIEWER`/`WRITTEN_TEST_TUTOR`，scene 正确；L382–394 含 12 设置键，与基线 L268 逐键逐值一致。④ 内存 SQLite 实际执行 V1+V2：建表 7、索引 4、种子 5/3/12，全部通过。 |
| B. 索引与运行参数 | 通过 | DATABASE L282–285 的 4 个索引名/列/顺序与基线 §6.1 L253 一致（含 `idx_chat_session_last(last_message_at DESC, archived)`）；基线 §6 L241 要求的 `journal_mode=WAL`、`busy_timeout=5000`、`synchronous=NORMAL`、Hikari `maximum-pool-size=1` 见 L67/L892/L980–983/L66/L895/L993，且 L1368 自检声明一致；`foreign_keys=on` 见 L983/L814–816。无矛盾。 |
| C. Flyway | 通过 | 迁移文件名 `V1__init_schema.sql`/`V2__seed_providers_and_prompts.sql` 见 L144–145、L152、L295，与基线 §6.3 L271 一致；`baseline-on-migrate: false`（L899）、`validate-on-migrate: true`（L900）、`clean-disabled: true`（L901）、`out-of-order: false`（L902）、`locations: classpath:db/migration`（L898）与基线 L273 一致。V3/V4 均标注“规划中，V0.1 不创建”：L1148、L1161、L1198、L1279、L1336，ER 侧 L333–339、L357–361、L482–551 同样标注。 |
| D. API 契约 | 通过 | ① 端点：脚本比对基线 §7.1（L289–316）与 API §4.1（L556–583），26 个方法+路径**完全一致**（0 缺失、0 多余）；§5 逐端点详解 26 个（L613–L2106）。② 统一信封 `success/data/error/traceId` 见 L184–234；鉴权 `X-ICP-Token` 见 L103–114（仅 `/health` 豁免）；分页 `page`(1 起)/`size`(默认 20，1–100) 见 L258–300；时间 ISO-8601 UTC 毫秒见 L91–101。③ SSE 六事件齐全：`start/delta/reasoning/usage/done/error`（L2193–2253），各事件 data 字段（L2257–2337、附录 A.9 L2928–2937）与基线 §7.3 L341–359 一致；`finishReason` 仅 `stop/length/cancelled/error`（L426–433、L2320、L2383–2388）；取消发 `done(cancelled)`、流内错误只发 `error`（L2233、L2357、L2361–2362）。④ 错误码：脚本比对基线 §7.4（L367–390）与 API §3.1（L482–505），22 项 code+HTTP 映射**完全一致**。 |
| E. 跨文档 | 不通过 | ① camelCase 映射：82 个 DB 列→camelCase 中仅 4 个未出现在 API（`setting_key`/`setting_value` 走扁平 `{key:value}`、`http_status`/`usage_estimated` 属 `ai_call_log` 内部字段不暴露，均符合 API L2923–2926、L2939–2946 的显式约定），映射表 L345–379、附录 L2802–2937 覆盖 `modelKey/baseUrl/keyHint/lastMessageAt/contextWindow` 等，**通过**。② ER 关系基数与 DATABASE 外键：ER L58–71 及 R-01..R-03（L560–562）与 DATABASE L808–810 一致（模型 CASCADE、会话 SET NULL、消息 CASCADE，3 条物理外键）；ER L579–596 的 UNIQUE/外键汇总与 DDL 一致；ER L647–663 字段核对表与实际列集合一致（脚本比对 7 表全等）。**通过**。③ SQLite 语法：V1/V2 在 SQLite 3.53.1 内存库执行成功；CHECK（role/status/protocol/scene）拒绝非法值、UNIQUE `(session_id,seq)`/`request_id` 生效、删除供应商级联删模型/会话置 NULL，无 SQLite 不支持特性（无 `ALTER COLUMN`/`ADD CONSTRAINT`/`AUTO_INCREMENT`）。**通过**。④ 跨文档矛盾：C-01（删除顺序）、C-02（title 长度）、C-03（错误码语义）、C-05（keyHint 格式）→ **不通过**（C-04 为 API 内部引用问题）。 |

## 非阻塞建议

1. `docs/DATABASE.md:161` 自述“表/列/索引/约束与基线 §6.1 逐字一致”措辞不准：DDL 为布尔列补充了 `CHECK (col IN (0,1))`、为时间列补充了 `DEFAULT strftime(...)`（基线 §6 已语义要求），建议改为“语义一致，DDL 为可执行化补全”。
2. `docs/API.md:2043` 把 `AI_PROVIDER_CONTEXT_TOO_LONG` 列入“流开始后 error 事件”；上下文装配发生在建流之前，建议明确其失败时机（普通 413 JSON 或 SSE `error` 二选一），避免实现分歧。
3. `docs/API.md:307`（§2.4）称“已结束/已取消的流再次取消返回 `cancelled=false`，不报错”，而 `docs/API.md:2090`、`L2099` 规定注册表清理后返回 404；建议统一幂等语义（如“未清理→`cancelled=false`；已清理→404”在 §2.4 也写明）。
4. `docs/DATABASE.md:124` 笔误：“`messages` 的 token 非负”应为`chat_message` 的 token。
5. `docs/ER-DIAGRAM.md:28` 图例“虚线（规划）”只列 `||..o{`，但 L67 规划关系使用 `|o..o{`；L27 已覆盖，可补全图例避免误读。

## 附：验证记录（可复现）

- 脚本比对：基线 §7.1 vs API §4.1 端点 → 26 vs 26，差异 0；基线 §7.4 vs API §3.1 错误码 → 22 vs 22，差异 0；基线 §6.2 vs DATABASE V2 设置键 → 12 vs 12，差异 0；基线 §6.1 列清单 vs V1 DDL → 7 表全等。
- Python 3（SQLite 3.53.1）内存库执行 DATABASE §3.1/§3.2 原文：表集合 7 + `sqlite_sequence`、索引 4、外键 3（`ai_model.CASCADE`、`chat_session.SET NULL`、`chat_message.CASCADE`）、种子 5/3/12、`created_at` 匹配 `^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z$`、非法 role/status/protocol 被 CHECK 拒绝、删除供应商级联删除模型——全部通过（本次验证为审查期本地自检，不代表产品测试）。

## 复审结论

复审日期：2026-11-30（本轮只读复核，未修改被审文档）。C-01..C-05 修复情况逐项核对如下。

| 编号 | 原级别 | 复审结果 | 证据 |
|---|---|---|---|
| C-01 | P1 | **PASS** | API §5.3.5 已改为“先调用 CredMan 删除凭据 → 再删除 DB 记录（级联模型）→ 提交事务”，凭据失败则整单失败/回滚（`docs/API.md:1083-1085`），L1076 触发条件同步为“整单失败并回滚，DB 记录保留”；与 `docs/DATABASE.md:829`、`docs/ER-DIAGRAM.md:643` 的“先凭据后 DB、不得逆序”一致。 |
| C-02 | P1 | **PASS** | DATABASE 数据字典 `title` 已改为“1–100 字符（与 API 契约一致）”（`docs/DATABASE.md:561`）；API 创建 `docs/API.md:1563`、PATCH `docs/API.md:1737` 均为 1–100，三处统一。 |
| C-03 | P2 | **PASS** | 原误用行已删除：`docs/API.md:2036` 现为 `CONFIG_KEY_UNAVAILABLE`（“未配置或读取失败”）；`CONFIG_CREDENTIAL_WRITE_FAILED` 仅保留在 §3.1 定义（L503）、创建供应商（L936）、更新供应商（L1043）等正确场景。顺带核对：L2037 已将 `AI_PROVIDER_CONTEXT_TOO_LONG` 明确为“建流前判定”的 413，L2043-2044 流内错误列表已移除该项，原非阻塞建议 #2 一并修复。 |
| C-04 | P2 | **PASS** | `docs/API.md:30` 已改为“见 §2.6 与 §10 附录 A”，无“附录 B”悬空引用（全文仅 §10 附录 A.x 与附录 C）。 |
| C-05 | P2 | **PASS** | 已统一为“仅密钥末 4 位字符，如 `f3a9`，不含前缀”：`docs/DATABASE.md:456`、`docs/DATABASE.md:474`；`docs/API.md:356`、`docs/API.md:866`、`docs/API.md:2814`。 |

**回归抽查（修复后重跑）**：
- 26 端点：API §4.1 与基线 §7.1 脚本比对，26 vs 26，**差异 0**（无缺失/多余/改名）。
- 22 错误码：API §3.1 与基线 §7.4 脚本比对，22 vs 22，code+HTTP 映射**完全一致**。
- 7 表：DATABASE V1 DDL 在 SQLite 3.53.1 内存库重新执行，表 7 张、索引 4 个、种子 5/3/12，`ai_model.CASCADE`/`chat_session.SET NULL`/`chat_message.CASCADE` 三条外键动作不变；`chat_session.title` 仍为 TEXT NOT NULL。
- SSE 六事件：`start/delta/reasoning/usage/done/error` 在 §6.3（L2193+）与附录 A.9 均齐全，data 字段与基线 §7.3 一致；`finishReason` 仍为 `stop/length/cancelled/error`。
- 未发现因修复引入的新增 P0/P1。

**残留（非阻塞）**：`docs/DATABASE.md:829` 末句“若 DB 删除成功而凭据删除失败（极少数竞态）”与同句规定的“先凭据后 DB”顺序在逻辑上不自洽（属修复前原文残留），建议改写为“若因异常中断/竞态出现凭据未删净，记录告警并在下次启动按 code 重试清理”；不影响本轮 C-01 判定。原非阻塞建议 #1/#3/#4/#5 未在本轮范围内修复，仍为文档措辞级建议。

**总体结论：PASS**（P0=0，P1=0；C-01..C-05 全部消除；无回归）。
