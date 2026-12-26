# Interview Copilot 本地 API 规范（API.md）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


> 本文档定义 Interview Copilot V0.1 本地 HTTP/SSE 接口契约，供 Electron 渲染进程（前端）、
> Spring Boot 服务端（后端）与测试三方共同遵循。
> **事实来源**：`docs/_design-baseline.md` §7（API 基线）；端点路径、请求/响应字段、SSE 事件、
> 错误码、鉴权头、分页约定均与该节逐字对齐。凡本文与基线不一致处，以基线为准。
> 本文中标注 `> 设计补充：...` 的内容，是基线未覆盖、由本文补全的实现级约定，不改变基线既有语义。

## 文档信息

| 项目 | 内容 |
|---|---|
| 文档名称 | API.md — Interview Copilot 本地 API 规范 |
| 文档版本 | v0.1.0 |
| 适用产品版本 | V0.1（`0.1.0`） |
| 日期 | 2026-11-30 |
| 状态 | 待评审确认（与设计基线同步的冻结候选） |
| 事实来源 | `docs/_design-baseline.md` §7（API 基线）、§4（运行时拓扑）、§8（AI 层）、§9（安全） |
| 关联文档 | ARCHITECTURE.md、DATABASE.md、AI-INTEGRATION.md、ELECTRON.md、SECURITY.md、TEST-PLAN.md |
| 接口实现范围 | 仅 V0.1 已定义端点；`/knowledge/**`、`/interviews/**`、`/written-tests/**`、`/stats/**` 为规划中（V0.2+） |
| 适用读者 | 前端开发、服务端开发、测试与联调人员 |

> 本文描述的是**接口契约**，不代表对应代码已完成或测试已通过；实现与测试进度以
> TASK-PLAN.md 与 TEST-PLAN.md 为准。

## 阅读约定

- **端点路径**一律相对于 Base URL 书写。完整 URL = `http://127.0.0.1:<port>/api/v1` + 端点路径。
- **JSON 示例**中的字段名严格采用 camelCase，与 DATABASE.md 的 snake_case 列名一一映射
  （见 §2.6 与 §10 附录 A），例如 `baseUrl`、`modelKey`、`keyHint`、`lastMessageAt`。
- `> 设计补充：...` 表示基线未规定、本文补全的约定；此类内容不得与基线冲突，冲突时基线优先。
- 示例中的 `...` 表示省略；`<port>`、`<uuid>`、`<id>` 表示运行时取值占位符。
- 时间统一为 UTC ISO-8601（毫秒 + `Z`），示例固定使用 `2026-11-30T01:02:03.456Z` 风格。
- 错误码是**稳定枚举**（基线 §7.4），本文不得新增；确需新增必须先改基线并登记 ADR。
- 示例仅用于说明字段形状，不代表示例数据的业务真实性（例如 id、token 均为占位值）。

## 目录

- §1 基础信息
- §2 通用约定
- §3 错误处理与错误码总表
- §4 端点总览
- §5 端点详解
- §6 SSE 流式协议专章
- §7 典型调用序列
- §8 未来接口清单（规划中）
- §9 版本策略与兼容性
- §10 附录：公共模型字段表
- §11 验收自检清单

---

## 1. 基础信息

### 1.1 Base URL 与端口

| 项目 | 值 |
|---|---|
| 协议 | HTTP（仅本机回环，不使用 HTTPS） |
| 监听主机 | `127.0.0.1`（服务端 `server.address=127.0.0.1`，不接受外部网卡） |
| 默认端口 | `18765` |
| 端口回退 | 18765 被占用时，Electron 主进程依次尝试 `18766`–`18774`（最多 10 次），选定后经环境变量 `ICP_PORT` 传给 Java |
| 路径前缀 | `/api/v1` |
| Base URL | `http://127.0.0.1:<port>/api/v1` |
| 端口发现方式 | 渲染进程经 preload 白名单方法 `icp:backend:get-endpoint`（`window.icp.backend.getEndpoint()`）取得 `{apiBase, token, status, message?}`；**不得硬编码端口** |

说明：

- 所有端点（含公开的 `/health`）都位于 `/api/v1` 前缀下。
- 端口仅在一次运行生命周期内有效；应用重启后端口与令牌都可能变化，客户端不得跨会话缓存。
- 服务端启动期间（Java 尚未就绪）请求会连接失败；客户端应等待 `icp:event:backend-status` 变为
  `READY` 后再发起业务请求。

### 1.2 传输格式与编码

| 项目 | 约定 |
|---|---|
| 字符集 | UTF-8 |
| 普通请求 `Content-Type` | `application/json;charset=UTF-8` |
| 普通响应 `Content-Type` | `application/json;charset=UTF-8` |
| SSE 响应 `Content-Type` | `text/event-stream;charset=UTF-8` |
| SSE 响应头 | `Cache-Control: no-cache`、`X-Accel-Buffering: no` |
| 请求体 | 仅 `POST`/`PUT`/`PATCH` 携带 JSON 对象；`GET`/`DELETE` 不带请求体 |
| 响应体 | 非 SSE 响应恒为一个 JSON 对象（统一响应信封，见 §2.1） |
| 压缩 | V0.1 不启用请求/响应压缩（本机调用，无收益） |
| 连接复用 | 允许 HTTP/1.1 keep-alive |

> 设计补充：请求体按 Spring MVC 默认解析（`@RequestBody`），非法 JSON 由框架拒绝，统一转换为
> COMMON_VALIDATION_FAILED（400），不透传 Jackson 原始异常报文。

### 1.3 时间格式

| 项目 | 约定 |
|---|---|
| 格式 | ISO-8601 UTC，精确到毫秒，以 `Z` 结尾：`YYYY-MM-DDThh:mm:ss.sssZ` |
| 示例 | `2026-11-30T01:02:03.456Z` |
| 时区 | 服务端一律返回 UTC；不返回本地时区偏移，不返回时间戳数字 |
| 存储 | SQLite 中为 TEXT，默认值 `strftime('%Y-%m-%dT%H:%M:%fZ','now')`（与 DATABASE.md 一致） |
| 客户端职责 | 展示前转换为用户本地时区；比较/排序直接按字符串即可（格式定长且 UTC） |

涉及时间的字段：`createdAt`、`updatedAt`、`lastMessageAt`、`startedAt`。

### 1.4 鉴权

| 项目 | 约定 |
|---|---|
| 鉴权头 | `X-ICP-Token: <token>` |
| 令牌来源 | Electron 主进程 `crypto.randomBytes(32).toString('hex')` 生成（64 位十六进制字符串），经环境变量 `ICP_LOCAL_TOKEN` 注入 Java；渲染进程经 preload 获取 |
| 生命周期 | 每次应用启动轮换；不落盘、不写日志 |
| 校验方式 | 服务端 `LocalTokenFilter` 常量时间比较（`MessageDigest.isEqual`），不做字符串 `equals` |
| 豁免端点 | 仅 `GET /api/v1/health` 公开（不校验令牌） |
| 缺失/无效 | HTTP 401，`SECURITY_UNAUTHORIZED` |
| 非本机来源 | HTTP 403，`SECURITY_FORBIDDEN`（含 Origin 不在白名单的情况） |
| 禁止位置 | 令牌不得出现在 URL 查询串、请求体、Referer、日志中 |

鉴权失败响应示例：

```json
{
  "success": false,
  "error": {
    "code": "SECURITY_UNAUTHORIZED",
    "message": "本地令牌缺失或无效",
    "details": {}
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

> 设计补充：CORS 预检 OPTIONS 请求不携带自定义头，因此不校验 X-ICP-Token（见 §1.6）。
> 所有 `/api/**` 业务端点（含 `/admin/shutdown`）都必须携带令牌；`/health` 用于启动期就绪探测，
> 必须保持公开。

### 1.5 traceId

| 项目 | 约定 |
|---|---|
| 生成 | 服务端 `TraceIdFilter` 为每个 HTTP 请求生成 UUID |
| 返回 | 非 SSE 响应的信封顶层 `traceId` 字段（成功与失败都有） |
| 日志 | 写入服务端日志，同时作为 MDC 字段贯穿同一次请求 |
| 排障用途 | 用户上报问题时提供 traceId，开发据此检索 `logs/server.log` |
| SSE 连接 | SSE 响应是事件流、不使用信封，因此**不随流返回 traceId**；排障改用客户端生成的 `requestId`（服务端写入 `ai_call_log.request_id`）关联日志 |

> 设计补充：SSE 场景下 requestId 是唯一的跨端关联键；服务端接受客户端自定义 requestId，
> 并在开始流式响应前落库 `ai_call_log`（不含提示词/回答内容）。

### 1.6 CORS 与仅本机限制

| 项目 | 约定 |
|---|---|
| 网络限制 | Tomcat 绑定 `127.0.0.1`，外部主机无法访问；不开放局域网/公网监听 |
| 允许的 Origin | 开发模式 `http://localhost:5173`；生产模式 `Origin: null`（Electron `file://` 页面） |
| 其他 Origin | 拒绝，返回 HTTP 403 `SECURITY_FORBIDDEN` |
| CORS 响应头 | `Access-Control-Allow-Origin`（回显允许的 Origin）、`Access-Control-Allow-Methods`、`Access-Control-Allow-Headers`、`Access-Control-Max-Age` |
| 允许方法 | `GET, POST, PUT, PATCH, DELETE, OPTIONS` |
| 允许请求头 | `Content-Type, X-ICP-Token` |
| Cookie | 不使用 Cookie（无 `Access-Control-Allow-Credentials`），因此不设 CSRF token；防护依赖自定义令牌头 + Origin 校验 |

预检请求响应（示例）：

```http
HTTP/1.1 204 No Content
Access-Control-Allow-Origin: http://localhost:5173
Access-Control-Allow-Methods: GET, POST, PUT, PATCH, DELETE, OPTIONS
Access-Control-Allow-Headers: Content-Type, X-ICP-Token
Access-Control-Max-Age: 600
```

> 设计补充：预检 OPTIONS 是唯一的 204 响应；其响应体为空，且不校验令牌。
> 生产模式 Origin 为 `null` 时同样回显 `Access-Control-Allow-Origin: null`。

### 1.7 版本前缀与命名

- 版本前缀固定 `/api/v1`，与产品版本 `0.1.0` 解耦（API 版本只在破坏性变更时升级，见 §9）。
- 资源路径使用小写复数名词：`/providers`、`/models`、`/prompts`、`/chat/sessions`。
- 动作型端点使用动词子路径：`/providers/{id}/test`、`/providers/{id}/models/sync`、
  `/chat/requests/{requestId}/cancel`、`/admin/shutdown`。
- 路径参数统一为数字主键（`{id}`）或字符串业务键（`{requestId}`）。

---

## 2. 通用约定

### 2.1 统一响应信封

除 `POST /chat/completions`（SSE 流）外，所有端点返回统一 JSON 信封。

**成功**：

```json
{
  "success": true,
  "data": {},
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败**：

```json
{
  "success": false,
  "error": {
    "code": "COMMON_VALIDATION_FAILED",
    "message": "参数校验失败",
    "details": {
      "fields": [
        { "field": "providerId", "message": "不能为空" }
      ]
    }
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

信封字段：

| 字段 | 类型 | 必含 | 说明 |
|---|---|---|---|
| `success` | boolean | 是 | `true` 成功 / `false` 失败 |
| `data` | object 或其他 JSON 值 | 成功时 | 业务载荷；不返回 `null` 的成功响应应使用 `{}` |
| `error` | object | 失败时 | 错误对象：`code`、`message`、`details` |
| `error.code` | string | 失败时 | 稳定错误码（§3） |
| `error.message` | string | 失败时 | 面向用户的中文简述，不含上游原始报文与敏感信息 |
| `error.details` | object | 失败时 | 附加信息，无内容时为 `{}`；常见 `details.fields`（数组） |
| `traceId` | string (UUID) | 是 | 服务端生成的追踪标识 |

规则：

- `success=true` 时不得出现 `error` 字段；`success=false` 时不得出现 `data` 字段。
- `error.details.fields` 为数组，元素形状 `{field, message}`，`field` 为 JSON 字段名（camelCase）。
- HTTP 状态码表达错误类别，信封进一步给出稳定错误码；客户端以 `error.code` 为分支依据，
  以 `error.message` 作兜底展示。
- 客户端必须忽略未知字段（前向兼容，见 §9.3）。

### 2.2 HTTP 状态码使用

| 状态码 | 含义 | 本 API 中的使用 |
|---|---|---|
| 200 | OK | 所有成功响应（含创建/更新/删除，均不使用 201/204 作为业务成功） |
| 204 | No Content | 仅 CORS 预检 `OPTIONS`（无响应体） |
| 400 | Bad Request | `COMMON_VALIDATION_FAILED`（参数/请求体校验失败） |
| 401 | Unauthorized | `SECURITY_UNAUTHORIZED`（令牌缺失或无效） |
| 403 | Forbidden | `SECURITY_FORBIDDEN`（Origin/来源不允许、越权） |
| 404 | Not Found | `COMMON_NOT_FOUND`、`AI_PROVIDER_NOT_FOUND` |
| 409 | Conflict | `COMMON_CONFLICT`（重复 requestId/唯一键）、`AI_PROVIDER_DISABLED`、`CONFIG_KEY_UNAVAILABLE` |
| 413 | Payload Too Large | `AI_PROVIDER_CONTEXT_TOO_LONG`（上下文超限） |
| 429 | Too Many Requests | `AI_PROVIDER_RATE_LIMITED`（上游限流） |
| 499 | Client Closed Request | `AI_CANCELLED`，**内部状态码**，不通过普通 HTTP 响应返回给前端（仅用于内部处理与日志） |
| 500 | Internal Server Error | `COMMON_INTERNAL_ERROR`、`CONFIG_CREDENTIAL_WRITE_FAILED`、`CONFIG_CREDENTIAL_DELETE_FAILED`、`DB_MIGRATION_FAILED` |
| 502 | Bad Gateway | `AI_PROVIDER_AUTH_FAILED`、`AI_PROVIDER_CONNECT_FAILED`、`AI_PROVIDER_BAD_RESPONSE`、`AI_STREAM_INTERRUPTED` |
| 503 | Service Unavailable | `COMMON_DB_BUSY`（SQLite 忙，可重试） |
| 504 | Gateway Timeout | `AI_PROVIDER_TIMEOUT`（连接/首包/空闲超时） |

> 设计补充：`DB_MIGRATION_FAILED` 发生在应用启动阶段，此时 HTTP 端口尚未对外提供业务服务；
> 前端只能通过后端进程异常退出/启动失败提示感知，不会收到该码的 HTTP 响应。

### 2.3 分页约定

仅列表型端点使用分页（`GET /chat/sessions`）。请求参数：

| 参数 | 类型 | 必填 | 默认 | 约束 |
|---|---|---|---|---|
| `page` | integer | 否 | `1` | 从 1 开始；`< 1` 报 `COMMON_VALIDATION_FAILED` |
| `size` | integer | 否 | `20` | `1`–`100`；超界报 `COMMON_VALIDATION_FAILED` |

响应 `data` 为 `PageResult`：

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": 12,
        "title": "JVM 内存模型",
        "scene": "QA",
        "messageCount": 4,
        "pinned": false,
        "archived": false,
        "createdAt": "2026-11-30T01:02:03.456Z",
        "updatedAt": "2026-11-30T01:03:10.000Z",
        "lastMessageAt": "2026-11-30T01:03:10.000Z"
      }
    ],
    "total": 42,
    "page": 1,
    "size": 20
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

规则：

- `items` 恒为数组（无数据时为 `[]`，不返回 `null`）。
- `total` 是满足过滤条件的记录总数（不是本页条数）；`total=0` 时 `items=[]`。
- 请求页码超出范围时返回空 `items`，HTTP 200，不报错。
- 非分页列表端点（如 `/providers`、`/prompts`、`/models`）返回 `{items:[...]}` 或直接数组，
  见各端点定义；它们不返回 `total/page/size`。

### 2.4 幂等性（requestId）

| 场景 | 幂等键 | 语义 |
|---|---|---|
| `POST /chat/completions` | `requestId`（请求体字段，必填） | 全局唯一；重复提交返回 409 `COMMON_CONFLICT`；用于流式取消与 `ai_call_log` 关联 |
| `POST /chat/requests/{requestId}/cancel` | 路径上的 `requestId` | 幂等：注册表项未清理时再次取消返回 `cancelled=false`（HTTP 200）；已清理后返回 404 `COMMON_NOT_FOUND` |
| `POST /providers/{id}/test` | 无 | 只读探测，可安全重复调用 |
| `POST /providers/{id}/models/sync` | 无 | 以 `UNIQUE(provider_id, model_key)` upsert，重复调用结果收敛 |
| `PUT`/`PATCH` | 资源主键 | 语义幂等：相同请求体重复提交结果一致（无 `updatedAt` 条件） |
| `DELETE` | 资源主键 | 幂等：首次删除成功，重复删除返回 404 `COMMON_NOT_FOUND` |

> 设计补充：V0.1 不引入通用 `Idempotency-Key` 请求头，也不做服务端幂等缓存；
> requestId 仅用于流式问答与取消。requestId 建议格式为 `req_` + 随机串，长度 1–128 的可见 ASCII
> （不含空白），格式不符按 `COMMON_VALIDATION_FAILED` 处理。

requestId 重复示例：

```json
{
  "success": false,
  "error": {
    "code": "COMMON_CONFLICT",
    "message": "请求已存在，请使用新的 requestId",
    "details": { "requestId": "req_2f1c9a7e" }
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

### 2.5 并发冲突处理

- **单写者约束**：SQLite 采用 `Hikari maximum-pool-size=1` + `journal_mode=WAL` +
  `busy_timeout=5000` + `synchronous=NORMAL`（与 DATABASE.md 一致），同一时刻只有一个写连接。
- **写竞争**：等待超过 `busy_timeout` 时返回 HTTP 503 `COMMON_DB_BUSY`；客户端应退避重试
  （建议 200–500 ms，最多 3 次）。
- **唯一键冲突**：`ai_provider.code`、`ai_model(provider_id, model_key)`、`prompt_template.code`、
  `ai_call_log.request_id` 冲突统一返回 409 `COMMON_CONFLICT`。
- **无乐观锁**：V0.1 表结构没有 `version` 列，`PUT`/`PATCH` 为“最后写入胜出”。
> 设计补充：前端对同一资源的编辑应串行提交，避免并发覆盖；后端不提供 ETag/If-Match。
- **级联影响**：删除供应商时其模型级联删除（`ON DELETE CASCADE`），关联会话的
  `providerId` 被置空（`ON DELETE SET NULL`）；前端应在删除前二次确认并提示影响。
- **长事务禁止**：保持事务短小；AI 调用等耗时操作不得持有写事务。

### 2.6 字段命名与数据库映射

JSON 一律 camelCase；SQLite 列名 snake_case；映射为机械转换（下划线后字母大写）。关键映射表：

| JSON 字段 | 数据库列 / 来源 | 说明 |
|---|---|---|
| `id` | `id` | 主键，整数 |
| `providerId` | `provider_id` | 供应商 ID |
| `sessionId` | `session_id` | 会话 ID |
| `modelKey` | `model_key` | 模型标识（如 `deepseek-chat`） |
| `baseUrl` | `base_url` | 供应商 API 基址 |
| `keyHint` | `key_hint` | 仅密钥末 4 位字符（如 `f3a9`，不含前缀） |
| `hasCredential` | 派生字段 | 是否存在可用凭据（不来自列） |
| `modelCount` | 派生字段 | 该供应商下模型数量（不来自列） |
| `extraHeaders` | `extra_headers` | 附加请求头 JSON（TEXT，透出为对象） |
| `isBuiltin` | `is_builtin` | 是否内置（SQLite 0/1 → JSON true/false） |
| `sortOrder` | `sort_order` | 排序值，越小越前 |
| `createdAt` | `created_at` | 创建时间 |
| `updatedAt` | `updated_at` | 更新时间 |
| `lastMessageAt` | `last_message_at` | 最近消息时间，可为 `null` |
| `messageCount` | `message_count` | 会话消息条数 |
| `promptCode` | `prompt_code` | 会话使用的模板 code，可为 `null` |
| `systemPrompt` | `system_prompt` | 会话级系统提示词覆盖，可为 `null` |
| `reasoningContent` | `reasoning_content` | 思维链内容，可为 `null` |
| `promptTokens` | `prompt_tokens` | 输入 token 数，可为 `null` |
| `completionTokens` | `completion_tokens` | 输出 token 数，可为 `null` |
| `latencyMs` | `latency_ms` | 耗时（毫秒），可为 `null` |
| `errorCode` | `error_code` | 失败时的错误码，可为 `null` |
| `errorMessage` | `error_message` | 失败时的错误信息，可为 `null` |
| `contextWindow` | `context_window` | 上下文窗口，可为 `null` |
| `maxOutputTokens` | `max_output_tokens` | 最大输出 token，可为 `null` |
| `supportsStream` | `supports_stream` | 是否支持流式 |
| `supportsReasoning` | `supports_reasoning` | 是否支持思维链 |
| `defaultTemperature` | `default_temperature` | 默认温度（REAL） |
| `isDefault` | `is_default` | 是否供应商默认模型 |

命名规则补充：

- 布尔值在 JSON 中为 `true`/`false`（数据库为 0/1），不使用 `"1"`/`"0"`。
- 列表字段恒为数组；可空标量字段显式返回 JSON `null`（不省略键），便于前端类型稳定。
- 字段名不得使用保留字式缩写（如不用 `prov`、`sess`）；一律完整语义命名。
- 服务端接收请求时同样按 camelCase 解析；未知字段被忽略（不报错），但不得依赖该行为传递业务参数。

### 2.7 枚举取值表

**scene（场景）**：

| 值 | 含义 | 存储/使用 |
|---|---|---|
| `QA` | 面试问答（V0.1 主场景） | `chat_session.scene` 默认值、`prompt_template.scene` |
| `MOCK_INTERVIEW` | 模拟面试（V0.2 使用） | 仅登记，V0.1 无对应流程 |
| `WRITTEN_TEST` | 笔试训练（V0.3 使用） | 仅登记，V0.1 无对应流程 |

**role（消息角色）**：

| 值 | 含义 |
|---|---|
| `system` | 系统提示消息（会话上下文装配用，小写） |
| `user` | 用户提问（小写） |
| `assistant` | AI 回答（小写） |

> 设计补充：role 在数据库中为小写枚举（CHECK 约束），API 原样透出，不做大小写转换。

**status（chat_message 状态）**：

| 值 | 含义 | 终态 |
|---|---|---|
| `PENDING` | 已创建、等待上游 | 否 |
| `STREAMING` | 正在流式接收 | 否 |
| `COMPLETED` | 正常完成 | 是 |
| `FAILED` | 失败（上游错误/流中断） | 是 |
| `CANCELLED` | 用户取消或客户端断开（保留已生成内容） | 是 |

**protocol（供应商协议）**：

| 值 | 含义 | 对应适配器 |
|---|---|---|
| `OPENAI_COMPATIBLE` | OpenAI 兼容协议（OpenAI/DeepSeek/自定义共用） | OpenAiCompatibleAdapter |
| `ANTHROPIC` | Anthropic Messages 协议 | AnthropicAdapter |
| `GEMINI` | Google Gemini 协议 | GeminiAdapter |

**finishReason（SSE 结束原因）**：

| 值 | 含义 | 消息状态 |
|---|---|---|
| `stop` | 模型自然结束 | `COMPLETED` |
| `length` | 达到输出上限而截断 | `COMPLETED` |
| `cancelled` | 用户取消 | `CANCELLED` |
| `error` | 流内错误（通常另有 `error` 事件） | `FAILED` |

**内置供应商 code（种子数据，与 DATABASE.md §种子一致）**：

| code | name | protocol | baseUrl |
|---|---|---|---|
| `openai` | OpenAI | `OPENAI_COMPATIBLE` | `https://api.openai.com/v1` |
| `deepseek` | DeepSeek | `OPENAI_COMPATIBLE` | `https://api.deepseek.com/v1` |
| `anthropic` | Anthropic | `ANTHROPIC` | `https://api.anthropic.com` |
| `gemini` | Google Gemini | `GEMINI` | `https://generativelanguage.googleapis.com/v1beta` |
| `openai-compatible` | 自定义 OpenAI 兼容 | `OPENAI_COMPATIBLE` | 空字符串（用户填写） |

### 2.8 可选字段与默认值

- 创建类请求中，未提供的可选字段按数据库默认值落库；响应返回落库后的实际值。
- 更新类请求（`PUT`/`PATCH`）为**部分更新**：只更新请求体中出现的字段，未出现的字段保持不变；
  `null` 表示显式置空（仅对允许为空的列有效，如 `systemPrompt`、`apiKey` 之外的凭据相关字段除外）。
- 布尔过滤参数（如 `archived`）省略时不作为过滤条件。
- 数值型字段（`temperature`、`maxOutputTokens`）需满足各端点声明范围；越界报
  `COMMON_VALIDATION_FAILED`。

### 2.9 请求头与响应头汇总

请求头：

| 头 | 必填 | 适用 | 说明 |
|---|---|---|---|
| `X-ICP-Token` | 是（`/health` 除外） | 全部端点 | 本地令牌 |
| `Content-Type` | 有请求体时 | `POST`/`PUT`/`PATCH` | 固定 `application/json;charset=UTF-8` |
| `Accept` | 否 | 全部 | 普通接口 `application/json`；流式接口建议 `text/event-stream` |
| `Origin` | 由浏览器自动携带 | 全部 | 需命中 §1.6 白名单 |

响应头：

| 头 | 适用 | 说明 |
|---|---|---|
| `Content-Type` | 全部 | `application/json;charset=UTF-8` 或 `text/event-stream;charset=UTF-8` |
| `Cache-Control: no-cache` | SSE | 禁止缓存流 |
| `X-Accel-Buffering: no` | SSE | 关闭中间层缓冲（开发/生产一致） |
| `Access-Control-Allow-*` | 跨域请求 | 见 §1.6 |

---

## 3. 错误处理与错误码总表

### 3.1 错误码总表

错误码为稳定枚举，与设计基线 §7.4 完全一致，**禁止随意新增**。HTTP 状态码与代码的映射是一对多关系。

| # | code | HTTP | 触发条件 | 典型出现位置 | 客户端建议动作 |
|---|---|---|---|---|---|
| 1 | `OK` | 200 | 成功（仅内部使用，不出现在 `error.code`） | — | 按成功处理 |
| 2 | `COMMON_INTERNAL_ERROR` | 500 | 未预期异常（空指针、编程错误、未映射异常） | 任意端点 | 展示“内部错误”；记录 traceId；不自动重试，提示重试一次 |
| 3 | `COMMON_VALIDATION_FAILED` | 400 | 参数校验失败（缺失必填、类型不符、越界、非法枚举值） | 任意端点 | 依据 `details.fields` 定位字段；修正后重试；不重试原请求 |
| 4 | `COMMON_NOT_FOUND` | 404 | 资源不存在（会话/模型/消息/requestId 未注册） | 资源类端点 | 刷新列表；回到列表页；不重试同一请求 |
| 5 | `COMMON_CONFLICT` | 409 | 唯一键冲突或重复请求（重复 `requestId`、重复 `code`、重复 `modelKey`） | 创建类、completions、模型同步 | 生成新键/去重后重试；重复 requestId 必须换新值 |
| 6 | `COMMON_DB_BUSY` | 503 | SQLite 写锁等待超时（`busy_timeout` 到期） | 写操作 | 退避重试（200–500 ms，≤3 次）；仍失败提示稍后再试 |
| 7 | `SECURITY_UNAUTHORIZED` | 401 | `X-ICP-Token` 缺失/无效/已轮换 | 全部（`/health` 除外） | 重新从 preload 获取令牌；重新握手后重试一次 |
| 8 | `SECURITY_FORBIDDEN` | 403 | 非本机来源、Origin 不在白名单、越权访问 | 全部 | 不重试；检查是否被外部页面/第三方进程调用 |
| 9 | `AI_PROVIDER_NOT_FOUND` | 404 | 供应商不存在（`providerId` 无效或已删除） | completions、供应商详情/更新/删除/测试/同步 | 刷新供应商列表；重新选择模型 |
| 10 | `AI_PROVIDER_DISABLED` | 409 | 供应商或其模型已禁用 | completions、test | 到供应商页启用后重试；不可重试原请求 |
| 11 | `AI_PROVIDER_AUTH_FAILED` | 502 | 上游 401/403（Key 错误、无权限、Key 被吊销） | completions、test | 提示“密钥无效”；引导重新填写 Key；不重试 |
| 12 | `AI_PROVIDER_RATE_LIMITED` | 429 | 上游 429 限流 | completions、test、模型同步 | 按 `retryAfterMs`（若有）或指数退避后重试；尊重上限 |
| 13 | `AI_PROVIDER_TIMEOUT` | 504 | 上游超时（连接 10 s / 首包 30 s / 空闲 60 s / 整体 300 s） | completions、test | 可重试（未产生 delta 时）；建议换模型或稍后重试 |
| 14 | `AI_PROVIDER_CONNECT_FAILED` | 502 | 网络不可达、DNS 失败、TLS 失败、端口拒绝 | completions、test、模型同步 | 检查本机网络与 `baseUrl`；可重试 |
| 15 | `AI_PROVIDER_BAD_RESPONSE` | 502 | 上游返回无法解析（非预期 JSON/SSE、字段缺失、模型列表不支持） | completions、test、模型同步 | 提示供应商响应异常；模型同步不支持时改为手工新增模型 |
| 16 | `AI_PROVIDER_CONTEXT_TOO_LONG` | 413 | 上下文超限（装配后超出 `contextWindow` 预算且无法继续截断；建流前判定，不进入流内 `error`） | completions（建流前） | 新建会话/减少上下文；提示用户精简问题；不重试 |
| 17 | `AI_STREAM_INTERRUPTED` | 502 | 流中断（连接被重置、上游提前断流、SSE 解析中断） | completions（流内 `error`） | 保留已生成内容；提示重试；重试使用新 requestId |
| 18 | `AI_CANCELLED` | 499 | 用户取消（内部状态码） | 取消流程、内部日志 | 不作为 HTTP 错误展示；按取消语义处理 |
| 19 | `CONFIG_KEY_UNAVAILABLE` | 409 | 凭据缺失（未配置 Key 或凭据读取失败） | completions、test | 引导用户到供应商页配置 API Key；不可重试 |
| 20 | `CONFIG_CREDENTIAL_WRITE_FAILED` | 500 | CredMan/DPAPI 写入失败 | 创建/更新供应商、手工/同步模型前写凭据 | 提示系统凭据存储不可用；不自动重试；检查系统安全存储 |
| 21 | `CONFIG_CREDENTIAL_DELETE_FAILED` | 500 | 凭据删除失败（整单失败并回滚，DB 记录保留） | 删除供应商 | 提示凭据清理失败并建议稍后重试；检查系统凭据存储；不自动重试 |
| 22 | `DB_MIGRATION_FAILED` | 500 | 启动迁移失败（应用拒绝启动） | 启动期（无 HTTP 响应） | 前端提示启动失败并提供“打开日志目录”；不可重试当前进程 |

### 3.2 `details` 结构约定

| code | `details` 可能字段 | 说明 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | `fields: [{field, message}]` | 至少一个字段错误；`field` 为 camelCase 字段名或参数名 |
| `COMMON_CONFLICT` | `requestId` / `code` / `modelKey` 等冲突键 | 便于客户端定位冲突来源 |
| `COMMON_NOT_FOUND` | `id` / `requestId` / `providerId` 等 | 回显被查询的键 |
| `AI_PROVIDER_RATE_LIMITED` | `retryAfterMs`（可选） | 由上游 `Retry-After` 换算（上限 10 s） |
| `AI_PROVIDER_*` | `upstreamStatus`（可选） | 上游 HTTP 状态码数字；**不含上游原始报文、Key、请求头** |
| 其他 | `{}` | 无附加信息时为空对象 |

> 设计补充：details 是“可空对象”，客户端不得依赖未在本文列出的 details 子字段；
> 服务端不得在 details 中回显 API Key、Authorization 头、完整上游响应体。

### 3.3 异常处理原则

1. **Controller 只抛业务异常**：`BusinessException(code, message, details)` 携带稳定错误码；
   Controller 不直接构造响应体、不 `try/catch` 吞异常、不返回原始异常文本。
2. **统一转换**：`GlobalExceptionHandler`（`@RestControllerAdvice`）把业务异常、参数校验异常、
   框架异常转换为 §2.1 失败信封；HTTP 状态由错误码映射表（§3.1）决定。
3. **traceId 贯穿**：异常处理时从 MDC 读取 traceId 写入响应与日志；日志保留异常栈（服务端），
   响应不返回异常栈。
4. **上游报文不透传**：AI 供应商异常（401/429/5xx）统一经 `AiProviderException` 归一化，
   仅映射为 `AI_PROVIDER_*` 稳定错误码；供应商原始响应体可能含敏感信息，禁止直接透传，
   必要时脱敏后截断为服务端日志。
5. **脱敏**：错误 `message` 与日志中不得出现 `sk-...`、`Bearer ...`、`x-api-key` 值；
   日志统一在 Appender 层做正则脱敏。
6. **参数校验**：Bean Validation 失败 → `COMMON_VALIDATION_FAILED` + `details.fields`；
   枚举值非法同样归入参数校验失败，不发散为非稳定错误码。
7. **数据库异常**：唯一键/约束冲突 → `COMMON_CONFLICT`；SQLite 忙 → `COMMON_DB_BUSY`；
   其余数据库异常 → `COMMON_INTERNAL_ERROR`（日志保留根因）。
8. **不泄漏实现**：错误 message 面向用户，使用中文；不暴露类名、SQL、文件路径、端口内部细节。
9. **开发/生产一致**：错误码与文案不因 `ICP_ENV=dev|prod` 变化；开发环境可在日志中输出更多上下文，
   但响应体一致。

### 3.4 客户端错误处理流程（建议）

1. 先按 HTTP 状态码分类：401 → 重新握手；403 → 停止调用；503 → 退避重试；其余进入第 2 步。
2. 读取 `error.code`，查错误码表（前端维护 `error-code → 中文文案` 映射，与 shared 常量一致）。
3. 若为 `COMMON_VALIDATION_FAILED`，展示首个 `details.fields[].message` 并聚焦对应输入框。
4. 若为 AI 类错误，展示“供应商 + 错误码 + 重试”三要素；流式场景保留已生成内容。
5. 记录 `traceId` 便于用户反馈；不把技术错误码直接作为主文案展示。

---

## 4. 端点总览

### 4.1 端点索引（V0.1 共 26 个）

| # | 方法 | 路径（相对 Base URL） | 用途 | 鉴权 | 成功载荷 |
|---|---|---|---|---|---|
| 1 | GET | `/health` | 健康检查（公开） | 否 | `{status,version,db,startedAt}` |
| 2 | GET | `/settings` | 读取全量设置 | 是 | `{key:value}` 映射 |
| 3 | PUT | `/settings` | 部分更新设置 | 是 | 更新后的全量设置映射 |
| 4 | GET | `/providers` | 供应商列表 | 是 | `{items:[Provider]}` |
| 5 | POST | `/providers` | 创建供应商 | 是 | `Provider` |
| 6 | GET | `/providers/{id}` | 供应商详情 | 是 | `Provider` |
| 7 | PUT | `/providers/{id}` | 更新供应商 | 是 | `Provider` |
| 8 | DELETE | `/providers/{id}` | 删除供应商并清理凭据 | 是 | `{id,deleted}` |
| 9 | POST | `/providers/{id}/test` | 连通性测试 | 是 | `{ok,latencyMs,models?}` |
| 10 | POST | `/providers/{id}/models/sync` | 同步远端模型 | 是 | `{imported,updated,items}` |
| 11 | GET | `/providers/{id}/models` | 该供应商模型列表 | 是 | `{items:[Model]}` |
| 12 | POST | `/providers/{id}/models` | 手工新增模型 | 是 | `Model` |
| 13 | PUT | `/models/{id}` | 更新模型 | 是 | `Model` |
| 14 | DELETE | `/models/{id}` | 删除模型 | 是 | `{id,deleted}` |
| 15 | GET | `/models?enabledOnly=true` | 聚合模型（选择器用） | 是 | `{items:[Model]}` |
| 16 | GET | `/prompts` | 提示词模板列表 | 是 | `{items:[PromptTemplate]}` |
| 17 | POST | `/chat/sessions` | 新建会话 | 是 | `Session` |
| 18 | GET | `/chat/sessions` | 分页/搜索会话 | 是 | `PageResult<Session>` |
| 19 | GET | `/chat/sessions/{id}` | 会话详情 | 是 | `Session` |
| 20 | PATCH | `/chat/sessions/{id}` | 改名/置顶/归档 | 是 | `Session` |
| 21 | DELETE | `/chat/sessions/{id}` | 删除会话（级联消息） | 是 | `{id,deleted}` |
| 22 | GET | `/chat/sessions/{id}/messages` | 消息列表（可增量） | 是 | `{items:[Message]}` |
| 23 | DELETE | `/chat/sessions/{id}/messages` | 清空消息 | 是 | `{sessionId,deletedCount}` |
| 24 | POST | `/chat/completions` | **SSE 流式问答（核心）** | 是 | SSE 事件流 / `{message}` |
| 25 | POST | `/chat/requests/{requestId}/cancel` | 取消进行中的流 | 是 | `{requestId,cancelled}` |
| 26 | POST | `/admin/shutdown` | 优雅关闭 | 是 | `{ok}` |

### 4.2 功能分组计数说明

按功能视角分组（列表、创建、详情、更新、删除、动作、嵌套资源）：

| 功能分组 | 端点数 | 包含端点 |
|---|---|---|
| 健康检查 | 1 | #1 |
| 设置 | 2 | #2–#3 |
| 供应商（providers） | 10 | #4–#12，加 #15 聚合模型查询（选择器按供应商维度消费） |
| 模型（models） | 4 | #11、#12（嵌套在供应商下的模型列表/新增）、#13、#14 |
| 提示词 | 1 | #16 |
| 会话（chat sessions） | 6 | #17–#21、#22（消息列表按会话维度消费） |
| 消息（messages） | 2 | #22、#23 |
| 流式问答 | 1 | #24 |
| 取消 | 1 | #25 |
| 管理 | 1 | #26 |

> 设计补充：上述功能分组存在视角重叠（嵌套端点在不同分组下重复计入），**唯一端点数以 §4.1 的
> 26 条为准**。文档中不新增基线未定义的端点；如需扩展必须先更新设计基线并登记 ADR。

---
## 5. 端点详解

每个端点的描述固定包含：用途、方法与路径、鉴权、请求头/路径参数/查询参数/请求体、
成功响应 JSON 示例、失败错误码列表、备注。公共模型字段定义见 §10 附录。

### 5.1 健康检查

#### GET /health

- **用途**：供 Electron 主进程启动期轮询就绪（间隔 250 ms，超时 45 s）、运维冒烟与前端状态展示。
- **方法与路径**：`GET /api/v1/health`
- **鉴权**：**不需要**（唯一公开端点；原因见 §1.4）。
- **请求头**：`Accept: application/json`（可选）。
- **路径参数**：无。 **查询参数**：无。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "status": "UP",
    "version": "0.1.0",
    "db": "UP",
    "startedAt": "2026-11-30T01:02:03.456Z"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `status` | string | 进程整体状态。V0.1 约定值 `UP`；DB 迁移完成且可读写才返回 `UP` |
| `version` | string | 后端构建版本，与产品版本一致（`0.1.0`） |
| `db` | string | 数据库状态：`UP` / `DOWN` |
| `startedAt` | string | 进程启动时间（UTC ISO-8601） |

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_FORBIDDEN` | 403 | Origin 不在白名单（外部页面尝试调用） |
| `COMMON_INTERNAL_ERROR` | 500 | 健康检查自身异常（正常情况下不应出现） |

**备注**：

- `/health` 只反映进程与数据库状态，不探测外部 AI 供应商连通性（供应商探测用 `/providers/{id}/test`）。
- Electron 以“HTTP 200 且 `data.status='UP'`”判定后端就绪；其他情况继续轮询直至超时，超时视为启动失败。
- 启动期若 Flyway 迁移失败，应用拒绝启动、不监听端口，因此不会返回 500；前端只能感知启动失败
  （`DB_MIGRATION_FAILED` 仅出现在服务端日志与启动失败提示中）。

---

### 5.2 设置

设置存储于 `app_setting(setting_key, setting_value, updated_at)`，值为 TEXT，**API 原样返回字符串**。
业务设置的唯一事实源在后端（ADR-012）；窗口几何等纯 UI 状态存于主进程 `window-state.json`，
**不通过本 API 读写**。

#### 5.2.1 GET /settings

- **用途**：读取全量设置（前端启动时加载）。
- **方法与路径**：`GET /api/v1/settings`
- **鉴权**：需要 `X-ICP-Token`。
- **路径/查询参数**：无。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "app.theme": "system",
    "app.language": "zh-CN",
    "ai.defaultProviderId": "2",
    "ai.defaultModelKey": "deepseek-chat",
    "chat.contextMessageLimit": "20",
    "chat.autoTitle": "true",
    "ui.floating.opacity": "0.92",
    "ui.floating.alwaysOnTop": "true",
    "ui.shortcut.toggleFloating": "CommandOrControl+Shift+Space",
    "ui.shortcut.quickSend": "CommandOrControl+Shift+Enter",
    "privacy.logPromptContent": "false",
    "tray.enabled": "true"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

设置键（初值与语义，与 DATABASE.md 种子数据一致）：

| 键 | 初值 | 语义 | 取值约束 |
|---|---|---|---|
| `app.theme` | `system` | 主题 | `system`/`light`/`dark` |
| `app.language` | `zh-CN` | 界面语言 | V0.1 仅 `zh-CN` |
| `ai.defaultProviderId` | 空 | 默认供应商 ID | 空或正整数字符串 |
| `ai.defaultModelKey` | 空 | 默认模型 key | 空或非空字符串 |
| `chat.contextMessageLimit` | `20` | 上下文携带的最近消息条数 | 整数 1–100 |
| `chat.autoTitle` | `true` | 是否自动生成会话标题 | `true`/`false` |
| `ui.floating.opacity` | `0.92` | 悬浮窗不透明度 | 0.6–1.0 |
| `ui.floating.alwaysOnTop` | `true` | 悬浮窗置顶 | `true`/`false` |
| `ui.shortcut.toggleFloating` | `CommandOrControl+Shift+Space` | 显示/隐藏悬浮窗快捷键 | Electron accelerator 字符串 |
| `ui.shortcut.quickSend` | `CommandOrControl+Shift+Enter` | 快捷发送快捷键 | Electron accelerator 字符串 |
| `privacy.logPromptContent` | `false` | 是否在日志记录提示词内容（默认关闭） | `true`/`false` |
| `tray.enabled` | `true` | 是否启用系统托盘 | `true`/`false` |

**失败错误码**：`SECURITY_UNAUTHORIZED` 401、`SECURITY_FORBIDDEN` 403、`COMMON_INTERNAL_ERROR` 500、
`COMMON_DB_BUSY` 503。

**备注**：

- 值全部为字符串；数值/布尔语义由客户端按上表解析（例如 `Number(v)`、`v === 'true'`）。
- `ai.defaultProviderId` 与 `ai.defaultModelKey` 允许为空字符串，表示未设置默认。
- 设置读取不触发任何外部网络请求。

#### 5.2.2 PUT /settings

- **用途**：部分更新设置（只更新请求体中出现的键）。
- **方法与路径**：`PUT /api/v1/settings`
- **鉴权**：需要 `X-ICP-Token`。

**请求头**：`Content-Type: application/json;charset=UTF-8`。

**请求体**：

```json
{
  "items": {
    "app.theme": "dark",
    "chat.contextMessageLimit": "30",
    "ui.floating.opacity": "0.88"
  }
}
```

**成功响应（HTTP 200）**：返回更新后的**全量**设置映射（形状同 GET /settings 的 `data`）。

```json
{
  "success": true,
  "data": {
    "app.theme": "dark",
    "app.language": "zh-CN",
    "ai.defaultProviderId": "2",
    "ai.defaultModelKey": "deepseek-chat",
    "chat.contextMessageLimit": "30",
    "chat.autoTitle": "true",
    "ui.floating.opacity": "0.88",
    "ui.floating.alwaysOnTop": "true",
    "ui.shortcut.toggleFloating": "CommandOrControl+Shift+Space",
    "ui.shortcut.quickSend": "CommandOrControl+Shift+Enter",
    "privacy.logPromptContent": "false",
    "tray.enabled": "true"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | `items` 缺失/非对象、键未登记、值不符合该键约束 |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_INTERNAL_ERROR` | 500 | 未预期异常 |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

校验失败示例：

```json
{
  "success": false,
  "error": {
    "code": "COMMON_VALIDATION_FAILED",
    "message": "参数校验失败",
    "details": {
      "fields": [
        { "field": "ui.floating.opacity", "message": "取值须在 0.6 到 1.0 之间" }
      ]
    }
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**备注**：

- 更新是原子的：任一键校验失败则整批不生效（不留部分写入）。
> 设计补充：未登记的键一律拒绝（防止拼写错误静默写入），返回 400 并在 details.fields 指出该键。
- 快捷键变化后由主进程监听设置变更并重新注册全局快捷键；注册冲突通过 IPC 结果返回，不属于本 API 范围。
- 更新 `ui.*` 设置时，渲染进程经 IPC 应用到窗口；本 API 只持久化配置值。

---

### 5.3 供应商管理

供应商（`ai_provider`）公共字段：`id`、`code`、`name`、`protocol`、`baseUrl`、`extraHeaders`、
`enabled`、`isBuiltin`、`sortOrder`、`createdAt`、`updatedAt`，以及派生字段 `hasCredential`、`keyHint`、
`modelCount`。**任何接口都不返回 `apiKey` 明文或凭据引用**（凭据存 Windows Credential Manager，
`target=InterviewCopilot:ai-provider:<providerCode>`）。

#### 5.3.1 GET /providers

- **用途**：供应商列表（供应商管理页）。
- **方法与路径**：`GET /api/v1/providers`
- **鉴权**：需要 `X-ICP-Token`。
- **查询参数**：无。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": 1,
        "code": "openai",
        "name": "OpenAI",
        "protocol": "OPENAI_COMPATIBLE",
        "baseUrl": "https://api.openai.com/v1",
        "keyHint": null,
        "hasCredential": false,
        "extraHeaders": null,
        "enabled": true,
        "isBuiltin": true,
        "sortOrder": 10,
        "modelCount": 0,
        "createdAt": "2026-11-30T01:02:03.456Z",
        "updatedAt": "2026-11-30T01:02:03.456Z"
      },
      {
        "id": 2,
        "code": "deepseek",
        "name": "DeepSeek",
        "protocol": "OPENAI_COMPATIBLE",
        "baseUrl": "https://api.deepseek.com/v1",
        "keyHint": "a1b2",
        "hasCredential": true,
        "extraHeaders": null,
        "enabled": true,
        "isBuiltin": true,
        "sortOrder": 20,
        "modelCount": 3,
        "createdAt": "2026-11-30T01:02:03.456Z",
        "updatedAt": "2026-11-30T01:05:00.000Z"
      }
    ]
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：`SECURITY_UNAUTHORIZED` 401、`SECURITY_FORBIDDEN` 403、`COMMON_INTERNAL_ERROR` 500、
`COMMON_DB_BUSY` 503。

**备注**：

- 返回全部供应商（含禁用），按 `sortOrder` 升序、`id` 升序排序。
- `hasCredential=false` 时 `keyHint` 为 `null`；用户配置后 `keyHint` 仅返回密钥末 4 位字符（如 `f3a9`），不含 `sk-` 等前缀。
- 列表返回模型数量 `modelCount`，不返回模型明细（模型明细用 5.3.8）。

#### 5.3.2 POST /providers

- **用途**：创建供应商（含“自定义 OpenAI 兼容”入口）。
- **方法与路径**：`POST /api/v1/providers`
- **鉴权**：需要 `X-ICP-Token`。

**请求体字段**：

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `code` | string | 是 | 唯一业务键；建议小写字母/数字/连字符；创建后不可修改 |
| `name` | string | 是 | 展示名 |
| `protocol` | string | 是 | 枚举 `OPENAI_COMPATIBLE`/`ANTHROPIC`/`GEMINI` |
| `baseUrl` | string | 是 | API 基址；不带尾部斜杠（适配器负责拼接） |
| `apiKey` | string | 否 | 明文密钥；服务端加密写入 CredMan，响应只回 `keyHint` |
| `extraHeaders` | object | 否 | 附加请求头（如企业网关租户头）；服务端序列化存 TEXT |
| `enabled` | boolean | 否 | 默认 `true` |
| `sortOrder` | integer | 否 | 默认 `0`，越小越前 |

请求示例：

```json
{
  "code": "my-gateway",
  "name": "公司 LLM 网关",
  "protocol": "OPENAI_COMPATIBLE",
  "baseUrl": "https://llm.example.com/v1",
  "apiKey": "sk-example-1234",
  "extraHeaders": { "X-Tenant": "team-a" },
  "enabled": true,
  "sortOrder": 100
}
```

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "id": 6,
    "code": "my-gateway",
    "name": "公司 LLM 网关",
    "protocol": "OPENAI_COMPATIBLE",
    "baseUrl": "https://llm.example.com/v1",
    "keyHint": "1234",
    "hasCredential": true,
    "extraHeaders": { "X-Tenant": "team-a" },
    "enabled": true,
    "isBuiltin": false,
    "sortOrder": 100,
    "modelCount": 0,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:02:03.456Z"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | 必填缺失、`protocol` 非法、`baseUrl` 非法、`code` 格式不符 |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_CONFLICT` | 409 | `code` 已存在 |
| `CONFIG_CREDENTIAL_WRITE_FAILED` | 500 | CredMan/DPAPI 写入失败（此时供应商记录不落库） |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

**备注**：

- 提供 `apiKey` 时：先写凭据、再落库；凭据写入失败则整单失败，避免“有供应商无 Key”的脏状态。
- 响应中 `hasCredential`/`keyHint` 表示凭据写入结果；`keyHint` 仅含密钥末 4 位字符（如 `f3a9`，示例 `1234` 即末 4 位），未提供 `apiKey` 时为 `false`/`null`。
> 设计补充：code 校验规则为 2–32 位、`[a-z0-9][a-z0-9-]*`，且不得与内置 code 冲突；
> protocol 与 baseUrl 不做强绑定（自定义网关也允许 GEMINI 协议），仅做 URL 基本合法性校验。

#### 5.3.3 GET /providers/{id}

- **用途**：供应商详情（编辑页）。
- **方法与路径**：`GET /api/v1/providers/{id}`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer，供应商主键）。
- **请求体**：无。

**成功响应（HTTP 200）**：`data` 为单个 `Provider` 对象。

```json
{
  "success": true,
  "data": {
    "id": 2,
    "code": "deepseek",
    "name": "DeepSeek",
    "protocol": "OPENAI_COMPATIBLE",
    "baseUrl": "https://api.deepseek.com/v1",
    "keyHint": "a1b2",
    "hasCredential": true,
    "extraHeaders": null,
    "enabled": true,
    "isBuiltin": true,
    "sortOrder": 20,
    "modelCount": 3,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:05:00.000Z"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `AI_PROVIDER_NOT_FOUND` | 404 | `id` 不存在 |
| `COMMON_VALIDATION_FAILED` | 400 | `id` 非正整数 |
| `COMMON_DB_BUSY` | 503 | 读库等待超时（WAL 下极少） |

**备注**：详情不返回凭据明文；也不返回密钥长度等可推断信息。

#### 5.3.4 PUT /providers/{id}

- **用途**：更新供应商；`apiKey` 非空则覆盖凭据。
- **方法与路径**：`PUT /api/v1/providers/{id}`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。

**请求体**：部分更新，允许字段 `name`、`protocol`、`baseUrl`、`apiKey`、`extraHeaders`、`enabled`、
`sortOrder`。`code` 与 `isBuiltin` 不可修改。

```json
{
  "name": "公司 LLM 网关（新）",
  "baseUrl": "https://llm2.example.com/v1",
  "apiKey": "sk-example-5678",
  "enabled": false
}
```

**成功响应（HTTP 200）**：更新后的 `Provider` 对象（`keyHint` 变为 `5678`，`updatedAt` 变化）。

```json
{
  "success": true,
  "data": {
    "id": 6,
    "code": "my-gateway",
    "name": "公司 LLM 网关（新）",
    "protocol": "OPENAI_COMPATIBLE",
    "baseUrl": "https://llm2.example.com/v1",
    "keyHint": "5678",
    "hasCredential": true,
    "extraHeaders": { "X-Tenant": "team-a" },
    "enabled": false,
    "isBuiltin": false,
    "sortOrder": 100,
    "modelCount": 0,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:10:00.000Z"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | 字段校验失败、尝试修改 `code`/`isBuiltin`、`apiKey` 为空白串以外的非法值 |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `AI_PROVIDER_NOT_FOUND` | 404 | `id` 不存在 |
| `CONFIG_CREDENTIAL_WRITE_FAILED` | 500 | 新 `apiKey` 写入凭据失败 |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

**备注**：

- `apiKey` 省略或空字符串 → 保留原凭据；非空 → 覆盖。
> 设计补充：code 作为 CredMan target 的一部分，创建后不可改；尝试修改返回 400 并在
> details.fields 说明。extraHeaders 传 {} 表示清空附加头，省略表示保持原值。

#### 5.3.5 DELETE /providers/{id}

- **用途**：删除供应商，并清理其凭据。
- **方法与路径**：`DELETE /api/v1/providers/{id}`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": { "id": 6, "deleted": true },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `AI_PROVIDER_NOT_FOUND` | 404 | `id` 不存在（含重复删除） |
| `CONFIG_CREDENTIAL_DELETE_FAILED` | 500 | 凭据删除失败（整单失败并回滚，DB 记录保留，见备注） |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

**备注**：

- 级联：该供应商下的 `ai_model` 全部级联删除；关联 `chat_session.providerId` 置空
  （`ON DELETE SET NULL`），历史会话仍可查看。
> 设计补充：删除链路顺序为“先调用 CredMan 删除凭据 → 再删除 DB 记录（级联模型）→ 提交事务”；
> 凭据删除失败则整单失败并回滚，DB 记录不删除，返回 `CONFIG_CREDENTIAL_DELETE_FAILED`
>（与 DATABASE §6.2、ER §8 一致，禁止逆序）。
> 内置供应商允许删除（isBuiltin 仅表示来源），但种子只在 V2 迁移执行一次，删除后不会自动重建；
> 前端应二次确认。

---
#### 5.3.6 POST /providers/{id}/test

- **用途**：连通性测试。**不产生对话费用**：优先调用供应商“模型列表”接口验证网络与鉴权，而不是发对话请求。
- **方法与路径**：`POST /api/v1/providers/{id}/test`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。 **查询参数**：无。
- **请求体**：无（可选 `{}`）。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "ok": true,
    "latencyMs": 312,
    "models": ["deepseek-chat", "deepseek-reasoner"]
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `ok` | boolean | 探测结论；`true` 表示网络可达且鉴权通过 |
| `latencyMs` | integer | 探测耗时（毫秒） |
| `models` | string[] | 可选；远端模型 key 列表（探测走模型列表接口时有值；否则可缺省） |

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `AI_PROVIDER_NOT_FOUND` | 404 | `id` 不存在 |
| `AI_PROVIDER_DISABLED` | 409 | 供应商或其模型已禁用 |
| `CONFIG_KEY_UNAVAILABLE` | 409 | 未配置 Key（`credentials` 缺失） |
| `AI_PROVIDER_AUTH_FAILED` | 502 | 上游 401/403 |
| `AI_PROVIDER_CONNECT_FAILED` | 502 | 网络不可达/DNS/TLS 失败 |
| `AI_PROVIDER_BAD_RESPONSE` | 502 | 上游响应无法解析 |
| `AI_PROVIDER_RATE_LIMITED` | 429 | 上游 429 |
| `AI_PROVIDER_TIMEOUT` | 504 | 连接/首包超时 |

**备注**：

- 测试不写 `ai_call_log`（不属于对话调用），不产生费用，不修改任何数据。
- `ok=false` 仅用于“网络可达但探测结论异常”的边缘情况；鉴权/网络/超时等失败以错误码返回，
  便于前端展示“供应商 + 错误码 + 重试”。
- `models` 只是远端模型 key 字符串数组，不落库；要落库请调用 5.3.7 同步。
> 设计补充：探测顺序为“有凭据 → 拉模型列表（GET /models 类）”；若供应商不支持模型列表，
> 返回 AI_PROVIDER_BAD_RESPONSE，提示改用 5.3.9 手工添加模型。

#### 5.3.7 POST /providers/{id}/models/sync

- **用途**：拉取远端模型列表并 upsert 到 `ai_model`。
- **方法与路径**：`POST /api/v1/providers/{id}/models/sync`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。 **查询参数**：无。 **请求体**：无（可选 `{}`）。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "imported": 2,
    "updated": 1,
    "items": [
      {
        "id": 11,
        "providerId": 2,
        "modelKey": "deepseek-chat",
        "displayName": "deepseek-chat",
        "contextWindow": null,
        "maxOutputTokens": null,
        "supportsStream": true,
        "supportsReasoning": false,
        "defaultTemperature": 0.7,
        "isDefault": true,
        "enabled": true,
        "sortOrder": 0,
        "createdAt": "2026-11-30T01:02:03.456Z",
        "updatedAt": "2026-11-30T01:06:00.000Z"
      },
      {
        "id": 12,
        "providerId": 2,
        "modelKey": "deepseek-reasoner",
        "displayName": "deepseek-reasoner",
        "contextWindow": null,
        "maxOutputTokens": null,
        "supportsStream": true,
        "supportsReasoning": true,
        "defaultTemperature": 0.7,
        "isDefault": false,
        "enabled": true,
        "sortOrder": 0,
        "createdAt": "2026-11-30T01:06:00.000Z",
        "updatedAt": "2026-11-30T01:06:00.000Z"
      }
    ]
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `imported` | integer | 新增模型数 |
| `updated` | integer | 已存在模型被更新的数量（`providerId+modelKey` 命中） |
| `items` | Model[] | 本次同步涉及的模型（新增 + 更新），按 `modelKey` 排序 |

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `AI_PROVIDER_NOT_FOUND` | 404 | `id` 不存在 |
| `AI_PROVIDER_DISABLED` | 409 | 供应商已禁用 |
| `CONFIG_KEY_UNAVAILABLE` | 409 | 未配置 Key |
| `AI_PROVIDER_AUTH_FAILED` | 502 | 上游 401/403 |
| `AI_PROVIDER_CONNECT_FAILED` | 502 | 网络不可达 |
| `AI_PROVIDER_BAD_RESPONSE` | 502 | 上游模型列表无法解析/该协议不支持模型列表 |
| `AI_PROVIDER_RATE_LIMITED` | 429 | 上游 429 |
| `AI_PROVIDER_TIMEOUT` | 504 | 上游超时 |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

**备注**：

- 同步是“只增不删”：远端已不存在的本地模型**不删除**，仅新增/更新，避免误删用户手工模型。
> 设计补充：upsert 以 UNIQUE(provider_id, model_key) 为准；已存在模型只更新远端可确认的
> displayName 初值，保留用户已有设置（enabled、isDefault、defaultTemperature、sortOrder、
> contextWindow、maxOutputTokens）；新增模型默认 enabled=true、supportsStream=true、
> defaultTemperature=0.7、sortOrder=0，除首个模型外 isDefault=false（首个模型自动置默认）。
- 同步结果整体在一个写事务内完成（SQLite 单写者，事务短小），中途失败不留半批数据。

#### 5.3.8 GET /providers/{id}/models

- **用途**：某供应商下的模型列表（供应商编辑页）。
- **方法与路径**：`GET /api/v1/providers/{id}/models`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。 **查询参数**：无。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": 11,
        "providerId": 2,
        "modelKey": "deepseek-chat",
        "displayName": "DeepSeek Chat",
        "contextWindow": 65536,
        "maxOutputTokens": 8192,
        "supportsStream": true,
        "supportsReasoning": false,
        "defaultTemperature": 0.7,
        "isDefault": true,
        "enabled": true,
        "sortOrder": 10,
        "createdAt": "2026-11-30T01:02:03.456Z",
        "updatedAt": "2026-11-30T01:02:03.456Z"
      }
    ]
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：`SECURITY_UNAUTHORIZED` 401、`SECURITY_FORBIDDEN` 403、`AI_PROVIDER_NOT_FOUND` 404、
`COMMON_VALIDATION_FAILED` 400（id 非法）、`COMMON_DB_BUSY` 503。

**备注**：返回全部模型（含禁用），按 `sortOrder` 升序、`id` 升序；不触发远端请求。

#### 5.3.9 POST /providers/{id}/models

- **用途**：手工新增模型（远端不支持模型列表时的主要入口）。
- **方法与路径**：`POST /api/v1/providers/{id}/models`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer，供应商主键）。

**请求体字段**：

| 字段 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `modelKey` | string | 是 | 供应商侧模型标识（如 `deepseek-chat`） |
| `displayName` | string | 是 | 界面展示名 |
| `contextWindow` | integer | 否 | 上下文窗口，可为 `null` |
| `maxOutputTokens` | integer | 否 | 最大输出 token，可为 `null` |
| `supportsStream` | boolean | 否 | 默认 `true` |
| `supportsReasoning` | boolean | 否 | 默认 `false` |
| `defaultTemperature` | number | 否 | 默认 `0.7`，范围 0–2 |
| `isDefault` | boolean | 否 | 默认 `false`；同供应商内互斥 |
| `enabled` | boolean | 否 | 默认 `true` |
| `sortOrder` | integer | 否 | 默认 `0` |

**请求示例**：

```json
{
  "modelKey": "my-model-v1",
  "displayName": "自定义模型 V1",
  "contextWindow": 32768,
  "maxOutputTokens": 4096,
  "supportsStream": true,
  "supportsReasoning": false,
  "defaultTemperature": 0.6,
  "isDefault": true,
  "enabled": true,
  "sortOrder": 10
}
```

**成功响应（HTTP 200）**：`data` 为新建 `Model` 对象。

```json
{
  "success": true,
  "data": {
    "id": 13,
    "providerId": 2,
    "modelKey": "my-model-v1",
    "displayName": "自定义模型 V1",
    "contextWindow": 32768,
    "maxOutputTokens": 4096,
    "supportsStream": true,
    "supportsReasoning": false,
    "defaultTemperature": 0.6,
    "isDefault": true,
    "enabled": true,
    "sortOrder": 10,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:02:03.456Z"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | 必填缺失、数值越界、`providerId` 非法 |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `AI_PROVIDER_NOT_FOUND` | 404 | `id` 不存在 |
| `COMMON_CONFLICT` | 409 | 同供应商下 `modelKey` 已存在 |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

**备注**：

> 设计补充：设置 isDefault=true 时，同供应商下其他模型的 isDefault 自动置 false（单事务内完成）。
- 手工模型与同步模型在同一张 `ai_model` 表，无来源标记；再次同步时按 `modelKey` 命中并更新。

---

### 5.4 模型管理（models 命名空间）

模型（`ai_model`）公共字段见附录 A.2。`PUT /models/{id}` 与 `DELETE /models/{id}` 直接操作模型主键，
不依赖供应商路径。

#### 5.4.1 PUT /models/{id}

- **用途**：更新模型（显示名、默认、启用、温度等）。
- **方法与路径**：`PUT /api/v1/models/{id}`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer，模型主键）。

**请求体**：部分更新。允许字段：`displayName`、`contextWindow`、`maxOutputTokens`、`supportsStream`、
`supportsReasoning`、`defaultTemperature`、`isDefault`、`enabled`、`sortOrder`。
**不允许**修改 `providerId`、`modelKey`。

```json
{
  "displayName": "DeepSeek 对话模型",
  "contextWindow": 65536,
  "isDefault": true,
  "enabled": true,
  "defaultTemperature": 0.5
}
```

**成功响应（HTTP 200）**：`data` 为更新后的 `Model` 对象。

```json
{
  "success": true,
  "data": {
    "id": 11,
    "providerId": 2,
    "modelKey": "deepseek-chat",
    "displayName": "DeepSeek 对话模型",
    "contextWindow": 65536,
    "maxOutputTokens": 8192,
    "supportsStream": true,
    "supportsReasoning": false,
    "defaultTemperature": 0.5,
    "isDefault": true,
    "enabled": true,
    "sortOrder": 10,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:12:00.000Z"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | 字段校验失败、尝试修改 `providerId`/`modelKey` |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_NOT_FOUND` | 404 | 模型 `id` 不存在 |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

**备注**：

- `isDefault=true` 时同供应商其他模型自动置 `false`（同 5.3.9）。
- 修改 `enabled=false` 不影响历史消息；只是该模型不再出现在可用选择器中。

#### 5.4.2 DELETE /models/{id}

- **用途**：删除模型。
- **方法与路径**：`DELETE /api/v1/models/{id}`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": { "id": 12, "deleted": true },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：`SECURITY_UNAUTHORIZED` 401、`SECURITY_FORBIDDEN` 403、`COMMON_NOT_FOUND` 404
（含重复删除）、`COMMON_VALIDATION_FAILED` 400（id 非法）、`COMMON_DB_BUSY` 503。

**备注**：历史会话与历史消息中的 `modelKey` 是快照文本，不随模型删除而变化；仅新请求不可再选该模型。

#### 5.4.3 GET /models

- **用途**：聚合模型列表，供问答页模型选择器使用。
- **方法与路径**：`GET /api/v1/models?enabledOnly=true`
- **鉴权**：需要 `X-ICP-Token`。

**查询参数**：

| 参数 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| `enabledOnly` | boolean | 否 | `false` | `true` 时仅返回启用模型（且其供应商也启用） |

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": 11,
        "providerId": 2,
        "providerCode": "deepseek",
        "providerName": "DeepSeek",
        "protocol": "OPENAI_COMPATIBLE",
        "modelKey": "deepseek-chat",
        "displayName": "DeepSeek Chat",
        "contextWindow": 65536,
        "maxOutputTokens": 8192,
        "supportsStream": true,
        "supportsReasoning": false,
        "defaultTemperature": 0.7,
        "isDefault": true,
        "enabled": true,
        "sortOrder": 10,
        "createdAt": "2026-11-30T01:02:03.456Z",
        "updatedAt": "2026-11-30T01:02:03.456Z"
      }
    ]
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：`SECURITY_UNAUTHORIZED` 401、`SECURITY_FORBIDDEN` 403、
`COMMON_VALIDATION_FAILED` 400（`enabledOnly` 非布尔）、`COMMON_DB_BUSY` 503。

**备注**：

> 设计补充：聚合列表不分页（模型数量小）；排序为供应商 sortOrder ASC → 模型 sortOrder ASC →
> model.id ASC；条目额外带 providerCode/providerName/protocol 派生字段，便于选择器分组展示
> （不落库，不属于 ai_model 列）。
- `enabledOnly=true` 时同时要求 `ai_model.enabled=1` 且 `ai_provider.enabled=1`。
- 该端点用于展示；真正发起问答仍必须在 `POST /chat/completions` 中传 `providerId` + `modelKey`，
  服务端会再次校验启用状态。

### 5.5 提示词模板

#### GET /prompts

- **用途**：提示词模板列表（问答页选择模板、设置页预览）。
- **方法与路径**：`GET /api/v1/prompts`
- **鉴权**：需要 `X-ICP-Token`。 **查询参数**：无。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": 1,
        "code": "QA_DEFAULT",
        "name": "面试问答教练",
        "scene": "QA",
        "content": "你是一位资深技术面试教练。请结合候选人简历与岗位...{{question}}",
        "variables": ["question", "context", "scene"],
        "isBuiltin": true,
        "createdAt": "2026-11-30T01:02:03.456Z",
        "updatedAt": "2026-11-30T01:02:03.456Z"
      }
    ]
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | integer | 主键 |
| `code` | string | 唯一业务码（如 `QA_DEFAULT`） |
| `name` | string | 展示名 |
| `scene` | string | 枚举 `QA`/`MOCK_INTERVIEW`/`WRITTEN_TEST` |
| `content` | string | 模板全文（含 `{{question}}`、`{{context}}`、`{{scene}}` 变量） |
| `variables` | string[] | 模板声明的变量名数组；数据库 `variables` 为 TEXT，透出为数组 |
| `isBuiltin` | boolean | 是否内置 |

**失败错误码**：`SECURITY_UNAUTHORIZED` 401、`SECURITY_FORBIDDEN` 403、`COMMON_INTERNAL_ERROR` 500、
`COMMON_DB_BUSY` 503。

**备注**：

- 内置模板：`QA_DEFAULT`（scene=QA）、`MOCK_INTERVIEWER`（scene=MOCK_INTERVIEW，V0.2 使用）、
  `WRITTEN_TEST_TUTOR`（scene=WRITTEN_TEST，V0.3 使用）。
> 设计补充：列表包含 content 全文（模板短小，一次返回避免二次请求）；按 scene、id 升序。
> V0.1 不提供模板 CRUD 端点，模板内容由 Flyway 种子维护；会话可通过 promptCode 引用。

---
### 5.6 会话管理（chat sessions）

会话（`chat_session`）公共字段：`id`、`title`、`scene`、`providerId`、`modelKey`、`promptCode`、
`systemPrompt`、`messageCount`、`pinned`、`archived`、`createdAt`、`updatedAt`、`lastMessageAt`。
其中 `providerId` 可为 `null`（供应商被删后置空），`lastMessageAt` 在无消息时为 `null`。

#### 5.6.1 POST /chat/sessions

- **用途**：新建会话（用户点击“新会话”，或流式问答在 `sessionId` 为空时自动建会话）。
- **方法与路径**：`POST /api/v1/chat/sessions`
- **鉴权**：需要 `X-ICP-Token`。

**请求体字段**（全部可选）：

| 字段 | 类型 | 默认 | 说明 |
|---|---|---|---|
| `title` | string | `新会话` | 会话标题；1–100 字符 |
| `scene` | string | `QA` | 枚举 `QA`/`MOCK_INTERVIEW`/`WRITTEN_TEST` |
| `providerId` | integer | 设置项 `ai.defaultProviderId`（可空） | 会话偏好供应商 |
| `modelKey` | string | 设置项 `ai.defaultModelKey`（可空） | 会话偏好模型 |
| `promptCode` | string | `QA_DEFAULT` | 会话引用的模板 code |

请求示例：

```json
{
  "title": "JVM 内存模型",
  "scene": "QA",
  "providerId": 2,
  "modelKey": "deepseek-chat",
  "promptCode": "QA_DEFAULT"
}
```

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "id": 12,
    "title": "JVM 内存模型",
    "scene": "QA",
    "providerId": 2,
    "modelKey": "deepseek-chat",
    "promptCode": "QA_DEFAULT",
    "systemPrompt": null,
    "messageCount": 0,
    "pinned": false,
    "archived": false,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:02:03.456Z",
    "lastMessageAt": null
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | `scene` 非法、`title` 超长、`providerId` 非正整数 |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

**备注**：

> 设计补充：`scene` 仅允许三枚举之一；V0.1 实际只支持 `QA` 流程，传 `MOCK_INTERVIEW`/
> `WRITTEN_TEST` 仅保存会话属性、不改变问答行为。`title` 省略时使用“新会话”，若
> `chat.autoTitle=true`，首次完成回答后由服务端据首个问题前 30 字自动改写标题。
- `systemPrompt` 不在创建请求中提供，后续可经 PATCH 端点写入（会话级覆盖，优先于模板）。

#### 5.6.2 GET /chat/sessions

- **用途**：分页/搜索会话列表（历史页、问答页侧边栏）。
- **方法与路径**：`GET /api/v1/chat/sessions`
- **鉴权**：需要 `X-ICP-Token`。

**查询参数**：

| 参数 | 类型 | 必填 | 默认 | 说明 |
|---|---|---|---|---|
| `page` | integer | 否 | `1` | 从 1 开始 |
| `size` | integer | 否 | `20` | 1–100 |
| `keyword` | string | 否 | 空 | 标题模糊搜索（`LIKE %keyword%`） |
| `archived` | boolean | 否 | 省略 | `true` 仅归档；`false` 仅未归档；省略则全部 |

**成功响应（HTTP 200）**：`PageResult<Session>`，形状同 §2.3 示例。

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": 12,
        "title": "JVM 内存模型",
        "scene": "QA",
        "providerId": 2,
        "modelKey": "deepseek-chat",
        "promptCode": "QA_DEFAULT",
        "systemPrompt": null,
        "messageCount": 4,
        "pinned": true,
        "archived": false,
        "createdAt": "2026-11-30T01:02:03.456Z",
        "updatedAt": "2026-11-30T01:03:10.000Z",
        "lastMessageAt": "2026-11-30T01:03:10.000Z"
      }
    ],
    "total": 42,
    "page": 1,
    "size": 20
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | `page`/`size` 越界、`archived` 非布尔 |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_DB_BUSY` | 503 | 读库等待超时（WAL 下极少） |

**备注**：

> 设计补充：排序为 pinned DESC（置顶优先）→ 最近活动 DESC（lastMessageAt，缺失回退
> createdAt）→ id DESC；keyword 仅匹配 title，不搜索消息正文（V0.1 避免对 chat_message 做全表 LIKE）。
- `total` 受 `keyword`/`archived` 过滤影响；默认 `archived` 省略时列表同时包含归档会话，
  前端可用 tab 切换时显式传 `archived=true/false`。

#### 5.6.3 GET /chat/sessions/{id}

- **用途**：会话详情（进入会话时拉取元信息与消息数量）。
- **方法与路径**：`GET /api/v1/chat/sessions/{id}`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。 **请求体**：无。

**成功响应（HTTP 200）**：`data` 为单个 `Session` 对象。

```json
{
  "success": true,
  "data": {
    "id": 12,
    "title": "JVM 内存模型",
    "scene": "QA",
    "providerId": 2,
    "modelKey": "deepseek-chat",
    "promptCode": "QA_DEFAULT",
    "systemPrompt": null,
    "messageCount": 4,
    "pinned": false,
    "archived": false,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:03:10.000Z",
    "lastMessageAt": "2026-11-30T01:03:10.000Z"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_NOT_FOUND` | 404 | 会话不存在（`id` 无效或已删除） |
| `COMMON_VALIDATION_FAILED` | 400 | `id` 非正整数 |
| `COMMON_DB_BUSY` | 503 | 读库等待超时 |

**备注**：详情**不内联消息正文**，消息通过 5.7.1 获取，避免大响应；`messageCount` 为消息条数快照。

#### 5.6.4 PATCH /chat/sessions/{id}

- **用途**：会话改名/置顶/归档（历史页操作）。
- **方法与路径**：`PATCH /api/v1/chat/sessions/{id}`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。

**请求体**（部分更新，至少一个字段）：

| 字段 | 类型 | 说明 |
|---|---|---|
| `title` | string | 新标题，1–100 字符 |
| `pinned` | boolean | 是否置顶 |
| `archived` | boolean | 是否归档 |
| `systemPrompt` | string \| null | 会话级系统提示词覆盖；`null` 表示清除 |

```json
{
  "title": "JVM 内存模型（复盘）",
  "pinned": true,
  "archived": false
}
```

**成功响应（HTTP 200）**：更新后的 `Session` 对象。

```json
{
  "success": true,
  "data": {
    "id": 12,
    "title": "JVM 内存模型（复盘）",
    "scene": "QA",
    "providerId": 2,
    "modelKey": "deepseek-chat",
    "promptCode": "QA_DEFAULT",
    "systemPrompt": null,
    "messageCount": 4,
    "pinned": true,
    "archived": false,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:20:00.000Z",
    "lastMessageAt": "2026-11-30T01:03:10.000Z"
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | 空对象、字段类型不符、`title` 超长 |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_NOT_FOUND` | 404 | 会话不存在 |
| `COMMON_DB_BUSY` | 503 | 写库等待超时 |

**备注**：

- 改名会同时更新 `updatedAt`，但**不**改写 `lastMessageAt`（活动时间只由消息变化驱动）。
> 设计补充：`systemPrompt` 支持写入是会话级覆盖能力的入口（装配优先级：会话覆盖 > 模板 >
> 默认），但 V0.1 前端不提供编辑入口；传入不得超过 8000 字符。

#### 5.6.5 DELETE /chat/sessions/{id}

- **用途**：删除会话（级联删除其消息）。
- **方法与路径**：`DELETE /api/v1/chat/sessions/{id}`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": { "id": 12, "deleted": true },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：`SECURITY_UNAUTHORIZED` 401、`SECURITY_FORBIDDEN` 403、`COMMON_NOT_FOUND` 404
（含重复删除）、`COMMON_VALIDATION_FAILED` 400（id 非法）、`COMMON_DB_BUSY` 503。

**备注**：`chat_message` 通过 `ON DELETE CASCADE` 级联删除；删除不可恢复，前端必须二次确认。
若该会话有进行中的流式请求，服务端同时取消上游请求并把消息标记 `CANCELLED`。

### 5.7 消息管理（messages）

消息（`chat_message`）公共字段：`id`、`sessionId`、`seq`、`role`、`content`、`reasoningContent`、
`status`、`providerId`、`modelKey`、`promptTokens`、`completionTokens`、`latencyMs`、`errorCode`、
`errorMessage`、`createdAt`。`seq` 在会话内从 1 递增（`UNIQUE(session_id, seq)`）。

#### 5.7.1 GET /chat/sessions/{id}/messages

- **用途**：拉取会话消息（进入会话、流式失败后恢复、增量补拉）。
- **方法与路径**：`GET /api/v1/chat/sessions/{id}/messages`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer，会话主键）。

**查询参数**：

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `afterSeq` | integer | 否 | 仅返回 `seq > afterSeq` 的消息（增量拉取；不传则返回全部） |

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "id": 34,
        "sessionId": 12,
        "seq": 1,
        "role": "user",
        "content": "请解释 JVM 内存模型，并说明 volatile 的作用。",
        "reasoningContent": null,
        "status": "COMPLETED",
        "providerId": 2,
        "modelKey": "deepseek-chat",
        "promptTokens": null,
        "completionTokens": null,
        "latencyMs": null,
        "errorCode": null,
        "errorMessage": null,
        "createdAt": "2026-11-30T01:02:03.456Z"
      },
      {
        "id": 35,
        "sessionId": 12,
        "seq": 2,
        "role": "assistant",
        "content": "JVM 内存模型主要由堆、方法区、虚拟机栈、本地方法栈和程序计数器构成……",
        "reasoningContent": "先拆解问题：内存区域 → volatile 语义 → 与 happens-before 的关系。",
        "status": "COMPLETED",
        "providerId": 2,
        "modelKey": "deepseek-chat",
        "promptTokens": 123,
        "completionTokens": 45,
        "latencyMs": 1234,
        "errorCode": null,
        "errorMessage": null,
        "createdAt": "2026-11-30T01:02:04.690Z"
      }
    ]
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_NOT_FOUND` | 404 | 会话不存在 |
| `COMMON_VALIDATION_FAILED` | 400 | `afterSeq` 为负或非整数 |
| `COMMON_DB_BUSY` | 503 | 读库等待超时 |

**备注**：

- 返回 `{items:[...]}`，**不分页**（单会话消息量受用户使用规模限制）；按 `seq` 升序。
> 设计补充：包含全部状态的消息（含尚在 STREAMING 的消息），客户端按 status 渲染：
> PENDING/STREAMING 展示加载态；FAILED 展示错误与“重试”；CANCELLED 保留已生成内容。
> 刷新页面后若发现某 STREAMING 消息在服务端已结束，以服务端状态为准。
- `afterSeq` 用于流式失败重连后补齐缺失消息；客户端应记录本地最大 `seq`。

#### 5.7.2 DELETE /chat/sessions/{id}/messages

- **用途**：清空会话消息（保留会话本身）。
- **方法与路径**：`DELETE /api/v1/chat/sessions/{id}/messages`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`id`（integer）。 **请求体**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": { "sessionId": 12, "deletedCount": 4 },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `sessionId` | integer | 被清空的会话 |
| `deletedCount` | integer | 实际删除的消息条数 |

**失败错误码**：`SECURITY_UNAUTHORIZED` 401、`SECURITY_FORBIDDEN` 403、`COMMON_NOT_FOUND` 404、
`COMMON_VALIDATION_FAILED` 400（id 非法）、`COMMON_DB_BUSY` 503。

**备注**：

> 设计补充：清空后同事务把 chat_session.message_count 归零、last_message_at 置 null、
> 并刷新 updated_at；seq 从 1 重新开始（因为旧消息已删除，UNIQUE(session_id, seq) 不冲突）。
- 若会话存在进行中的流式请求，服务端同时取消并经 SSE 发 `done(cancelled)`。

---
### 5.8 流式问答（核心接口）

#### POST /chat/completions

- **用途**：发起一次问答；`stream=true` 时以 SSE 流式返回（核心链路），`stream=false` 时返回普通 JSON。
- **方法与路径**：`POST /api/v1/chat/completions`
- **鉴权**：需要 `X-ICP-Token`。
- **请求头**：`Content-Type: application/json;charset=UTF-8`；
  流式建议 `Accept: text/event-stream`（服务端不强制，按 `stream` 字段决定响应形态）。
- **路径/查询参数**：无。

**请求体（完整示例，与设计基线 §7.2 逐字段一致）**：

```json
{
  "requestId": "req_2f1c9a7e",
  "sessionId": 12,
  "question": "请解释 JVM 内存模型，并说明 volatile 的作用。",
  "providerId": 2,
  "modelKey": "deepseek-chat",
  "scene": "QA",
  "promptCode": "QA_DEFAULT",
  "systemPrompt": null,
  "temperature": 0.7,
  "maxOutputTokens": 2048,
  "stream": true
}
```

| 字段 | 类型 | 必填 | 默认 | 约束与语义 |
|---|---|---|---|---|
| `requestId` | string | 是 | — | 全局唯一；重复 → 409 `COMMON_CONFLICT`；用于取消与日志关联 |
| `sessionId` | integer | 否 | `null` | 为空则自动建会话，标题取问题前 30 字 |
| `question` | string | 是 | — | 用户提问；1–20000 字符，不允许全空白 |
| `providerId` | integer | 是 | — | 必须存在、启用、且有可用凭据 |
| `modelKey` | string | 是 | — | 必须属于该供应商、启用 |
| `scene` | string | 否 | 会话 scene，否则 `QA` | 枚举 `QA`/`MOCK_INTERVIEW`/`WRITTEN_TEST` |
| `promptCode` | string | 否 | 会话 promptCode，否则 `QA_DEFAULT` | 提示词模板 code |
| `systemPrompt` | string \| null | 否 | `null` | 会话级系统提示词覆盖；优先于模板 |
| `temperature` | number | 否 | 模型 `defaultTemperature`，否则 `0.7` | 0–2 |
| `maxOutputTokens` | integer | 否 | 模型 `maxOutputTokens`，否则 `2048` | 1–32768 |
| `stream` | boolean | 否 | `true` | `true` → SSE；`false` → 普通 JSON |

**成功响应 A（`stream=true`）**：`Content-Type: text/event-stream;charset=UTF-8`，
响应体为 SSE 事件序列（`start`/`delta`/`reasoning`/`usage`/`done`/`error`），详见 §6。

```http
HTTP/1.1 200 OK
Content-Type: text/event-stream;charset=UTF-8
Cache-Control: no-cache
X-Accel-Buffering: no

event: start
data: {"requestId":"req_2f1c9a7e","sessionId":12,"userMessageId":34,"assistantMessageId":35}

event: delta
data: {"content":"JVM"}

event: delta
data: {"content":" 内存模型"}

event: usage
data: {"promptTokens":123,"completionTokens":45,"totalTokens":168}

event: done
data: {"assistantMessageId":35,"finishReason":"stop","latencyMs":1234}
```

**成功响应 B（`stream=false`）**：普通 JSON 信封，`data.message` 为已完成的 assistant 消息。

```json
{
  "success": true,
  "data": {
    "message": {
      "id": 35,
      "sessionId": 12,
      "seq": 2,
      "role": "assistant",
      "content": "JVM 内存模型主要由堆、方法区、虚拟机栈、本地方法栈和程序计数器构成……",
      "reasoningContent": null,
      "status": "COMPLETED",
      "providerId": 2,
      "modelKey": "deepseek-chat",
      "promptTokens": 123,
      "completionTokens": 45,
      "latencyMs": 1234,
      "errorCode": null,
      "errorMessage": null,
      "createdAt": "2026-11-30T01:02:04.690Z"
    }
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码（流开始前，返回普通 JSON 错误信封）**：

| code | HTTP | 触发条件 |
|---|---|---|
| `COMMON_VALIDATION_FAILED` | 400 | 必填缺失、枚举非法、数值越界、`requestId` 格式非法 |
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_NOT_FOUND` | 404 | `sessionId` 指定的会话不存在 |
| `AI_PROVIDER_NOT_FOUND` | 404 | `providerId` 不存在 |
| `COMMON_CONFLICT` | 409 | `requestId` 重复 |
| `AI_PROVIDER_DISABLED` | 409 | 供应商或其模型已禁用 |
| `CONFIG_KEY_UNAVAILABLE` | 409 | 供应商无可用凭据（未配置或读取失败） |
| `AI_PROVIDER_CONTEXT_TOO_LONG` | 413 | 上下文装配后超出模型 `contextWindow` 预算且无法继续截断（建流前判定） |
| `COMMON_INTERNAL_ERROR` | 500 | 未预期异常 |
| `COMMON_DB_BUSY` | 503 | 建会话/写消息时等待超时 |

**失败错误码（流开始后，仅通过 `event: error` 发送，不返回 JSON 信封）**：

`AI_PROVIDER_AUTH_FAILED`、`AI_PROVIDER_RATE_LIMITED`、`AI_PROVIDER_TIMEOUT`、
`AI_PROVIDER_CONNECT_FAILED`、`AI_PROVIDER_BAD_RESPONSE`、`AI_STREAM_INTERRUPTED`；
错误事件后立即结束流（不再发 `done`）。

**备注**：

- 服务端在开始 SSE 前完成全部前置校验（供应商/模型/凭据/会话）与上下文装配（超出
  `contextWindow` 预算返回 413 `AI_PROVIDER_CONTEXT_TOO_LONG`，不进入流内 `error`）；
  一旦响应头已提交为 `text/event-stream`，后续错误只能走流内 `error` 事件。
- 每次调用落两条消息：`user`（seq 小）与 `assistant`（seq 大，初始 `PENDING`→`STREAMING`→终态）；
  同时写 `ai_call_log`（`request_id` 唯一，不记录提示词/回答内容）。
- 客户端断开（`SseEmitter.onCompletion/onError`）→ 取消上游请求，assistant 消息标记 `CANCELLED`。
- 自动建会话时：若 `chat.autoTitle=true`，标题取问题前 30 字；否则为“新会话”。
- 同一 `requestId` 只允许一个进行中的流；并发多会话问答互不影响（各自独立 requestId）。
- 非流式 `stream=false` 仍受整体超时 300 s 约束，超时返回 504（未产生响应体时）。

---

### 5.9 取消流式请求

#### POST /chat/requests/{requestId}/cancel

- **用途**：取消进行中的流式问答（用户点击“停止”，或切换会话时清理）。
- **方法与路径**：`POST /api/v1/chat/requests/{requestId}/cancel`
- **鉴权**：需要 `X-ICP-Token`。
- **路径参数**：`requestId`（string，`POST /chat/completions` 中使用的请求 ID）。
- **请求体**：无。 **查询参数**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": { "requestId": "req_2f1c9a7e", "cancelled": true },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `requestId` | string | 回显被取消的请求 ID |
| `cancelled` | boolean | `true` 取消成功；`false` 表示流已结束/已取消（幂等） |

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_NOT_FOUND` | 404 | `requestId` 从未注册（未发起过或已过期清理） |
| `COMMON_VALIDATION_FAILED` | 400 | `requestId` 为空/格式非法 |
| `COMMON_DB_BUSY` | 503 | 更新消息状态时等待超时 |

**备注**：

- 取消是**协作式**：服务端关闭上游流，SSE 侧发送 `done` 且 `finishReason=cancelled`，
  assistant 消息状态置 `CANCELLED`，**保留已生成内容**（不删除、不截断）。
- 幂等：流已结束但注册表项**尚未清理**时，重复调用返回 `cancelled=false`（HTTP 200）；
  注册表项**已清理**后返回 404 `COMMON_NOT_FOUND`。两种结果都表示“已结束”，客户端均不报错。
- 取消注册表（`requestId → CancellationToken`）在流结束或断开后清理；清理时机由服务端决定。
> 设计补充：取消只影响对应 requestId，不影响同会话其他请求；已落库内容不回滚。

---

### 5.10 优雅关闭

#### POST /admin/shutdown

- **用途**：应用退出时由 Electron 主进程调用，触发 Java 侧优雅关闭（释放端口、关闭 Hikari/HttpClient、刷日志）。
- **方法与路径**：`POST /api/v1/admin/shutdown`
- **鉴权**：需要 `X-ICP-Token`（与所有 `/api/**` 一致，不因是管理端点而豁免）。
- **请求体**：无。 **查询参数**：无。

**成功响应（HTTP 200）**：

```json
{
  "success": true,
  "data": { "ok": true },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**失败错误码**：

| code | HTTP | 触发条件 |
|---|---|---|
| `SECURITY_UNAUTHORIZED` | 401 | 令牌缺失/无效 |
| `SECURITY_FORBIDDEN` | 403 | Origin 不允许 |
| `COMMON_INTERNAL_ERROR` | 500 | 关闭流程初始化异常 |

**备注**：

- 响应先返回，随后异步关闭；调用方应预期连接可能被快速中断，无需重试成功响应。
- Electron 侧流程：`before-quit` → `POST /admin/shutdown` → 等待进程退出 ≤5 s →
  超时 `taskkill /PID <pid> /T /F`；因此本端点超时/失败不应阻塞退出。
- 关闭期间不再接受新业务请求；进行中的 SSE 流会以 `done(cancelled)` 或连接中断结束。
> 设计补充：本端点仅由主进程调用，前端渲染进程不使用；重复调用返回成功或连接失败均属正常。

---
## 6. SSE 流式协议专章

SSE（Server-Sent Events）承载 `POST /api/v1/chat/completions` 的流式回答。客户端**不使用
`EventSource`**（ADR-007：EventSource 不支持 POST、自定义头与 AbortController），改用
`fetch` + `ReadableStream` 手动解析。

### 6.1 请求

- 方法/路径：`POST /api/v1/chat/completions`
- 请求头：

```http
Content-Type: application/json;charset=UTF-8
X-ICP-Token: <token>
Accept: text/event-stream
```

- 请求体：与 §5.8 相同，`"stream": true`（省略时默认 `true`）。完整示例：

```json
{
  "requestId": "req_2f1c9a7e",
  "sessionId": 12,
  "question": "请解释 JVM 内存模型，并说明 volatile 的作用。",
  "providerId": 2,
  "modelKey": "deepseek-chat",
  "scene": "QA",
  "promptCode": "QA_DEFAULT",
  "systemPrompt": null,
  "temperature": 0.7,
  "maxOutputTokens": 2048,
  "stream": true
}
```

### 6.2 响应头

```http
HTTP/1.1 200 OK
Content-Type: text/event-stream;charset=UTF-8
Cache-Control: no-cache
X-Accel-Buffering: no
```

| 头 | 值 | 说明 |
|---|---|---|
| `Content-Type` | `text/event-stream;charset=UTF-8` | SSE 媒体类型，UTF-8 |
| `Cache-Control` | `no-cache` | 禁止缓存事件流 |
| `X-Accel-Buffering` | `no` | 关闭代理缓冲，保证逐事件到达 |

> 设计补充：不使用 HTTP 压缩；不使用 `Connection: close`，由客户端/服务端任一侧结束。
> V0.1 不设置 `id:` 与 `retry:` 字段（不支持 Last-Event-ID 断点续传，见 §6.9）。

### 6.3 事件序列

**正常完成（happy path）**：

```text
event: start
data: {"requestId":"req_2f1c9a7e","sessionId":12,"userMessageId":34,"assistantMessageId":35}

event: delta
data: {"content":"JVM"}

event: delta
data: {"content":" 内存模型"}

event: reasoning
data: {"content":"先拆解问题：内存区域 → volatile 语义 → happens-before。"}

event: delta
data: {"content":"主要由堆、方法区、虚拟机栈……"}

event: usage
data: {"promptTokens":123,"completionTokens":45,"totalTokens":168}

event: done
data: {"assistantMessageId":35,"finishReason":"stop","latencyMs":1234}
```

**流内错误**：

```text
event: start
data: {"requestId":"req_2f1c9a7e","sessionId":12,"userMessageId":34,"assistantMessageId":35}

event: delta
data: {"content":"JVM"}

event: error
data: {"code":"AI_STREAM_INTERRUPTED","message":"上游流中断","retryable":true}
```

> 错误事件后**立即结束**，不再发送 `done`。

**心跳（无业务事件时，每 15 s）**：

```text
: ping
```

事件顺序约束：

| 顺序 | 事件 | 次数 | 说明 |
|---|---|---|---|
| 1 | `start` | 1 | 必发；流已建立并落库后立即发送 |
| 2 | `delta` | 0..n | 正文增量；可为 0 次 |
| 3 | `reasoning` | 0..n | 思维链增量；可与 `delta` 交错 |
| 4 | `usage` | 0..1 | 供应商返回用量时发送；成功路径通常在 `done` 前 |
| 5 | `done` | 0..1 | 正常/取消结束；与 `error` 互斥 |
| 6 | `error` | 0..1 | 失败结束；发送后立即断流，无 `done` |

> 设计补充：start 必为第一事件；心跳可出现在任意两个事件之间（含 start 之前）。
> 客户端必须容忍“未知事件名”“data 为空”“事件乱序之外的重复心跳”，不得因未知事件崩溃。

### 6.4 各事件 data 完整示例

**start**（流开始）：

```json
{
  "requestId": "req_2f1c9a7e",
  "sessionId": 12,
  "userMessageId": 34,
  "assistantMessageId": 35
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `requestId` | string | 回显请求 ID，用于取消与日志关联 |
| `sessionId` | integer | 实际会话 ID（自动建会话时为新建的 ID） |
| `userMessageId` | integer | 本次提问落库的消息 ID |
| `assistantMessageId` | integer | 待生成的回答消息 ID（`PENDING`/`STREAMING`） |

**delta**（正文增量）：

```json
{ "content": "JVM" }
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `content` | string | 正文增量片段；客户端按到达顺序拼接 |

**reasoning**（思维链增量）：

```json
{ "content": "先拆解问题：内存区域 → volatile 语义 → happens-before。" }
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `content` | string | 思维链增量；模型不支持思维链时不出现该事件 |

**usage**（用量，可选）：

```json
{ "promptTokens": 123, "completionTokens": 45, "totalTokens": 168 }
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `promptTokens` | integer | 输入 token 数 |
| `completionTokens` | integer | 输出 token 数 |
| `totalTokens` | integer | 合计；通常等于前两者之和 |

> 设计补充：usage 事件不携带“是否估算”标记；供应商未返回用量时服务端按
> ceil(字符数/4) 估算并落库 ai_call_log.usage_estimated=1，但事件中的数值仍是估算值，
> 客户端不得据此计费或精确统计。供应商不支持用量时可以不发 usage 事件。

**done**（结束）：

```json
{ "assistantMessageId": 35, "finishReason": "stop", "latencyMs": 1234 }
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `assistantMessageId` | integer | 结束的 assistant 消息 ID |
| `finishReason` | string | 结束原因：`stop`/`length`/`cancelled`/`error` |
| `latencyMs` | integer | 从请求开始到结束的耗时（毫秒） |

**error**（流内错误）：

```json
{
  "code": "AI_PROVIDER_TIMEOUT",
  "message": "供应商响应超时",
  "retryable": true
}
```

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | string | 稳定错误码（§3.1 中 AI 类错误码） |
| `message` | string | 中文简述，已脱敏（不含上游原始报文） |
| `retryable` | boolean | 表示“在未产生 delta 前重试可能成功”；不是无条件可重试 |

### 6.5 心跳

- 服务端每 **15 s** 发送一次注释心跳 `: ping`（以冒号开头的 SSE 注释行，不带 `event:`/`data:`）。
- 心跳目的：防止中间层/客户端读超时，让前端能区分“服务端健在但模型未吐字”与“连接已死”。
- 客户端处理：**忽略所有以 `:` 开头的行**；心跳不计入事件、不更新 UI、不触发重试。
- 若超过约 30 s（两倍心跳间隔）未收到任何字节（含心跳），客户端可视为连接假死并 abort 后重试。

> 设计补充：心跳与业务事件可相邻发送；同一帧内不混排。心跳仅在连接存活期间发送，
> 流结束后不再发送。

### 6.6 取消语义

取消入口：`POST /api/v1/chat/requests/{requestId}/cancel`（§5.9），或客户端 abort 连接（§6.7）。

| 步骤 | 服务端行为 |
|---|---|
| 1 | 根据 `requestId` 找到 `CancellationToken`，关闭上游 HTTP 流 |
| 2 | 停止向 SSE 写入 `delta`/`reasoning` |
| 3 | 若已获取 usage 则先发 `usage`（可选），随后发 `done` 且 `finishReason=cancelled`；不再发 `error` |
| 4 | assistant 消息状态置 `CANCELLED`，**保留已生成内容**，`latencyMs` 为实际耗时 |
| 5 | 清理注册表项；清理前再次取消返回 `cancelled=false`（HTTP 200），清理后返回 404 `COMMON_NOT_FOUND` |

取消相关的错误码：`AI_CANCELLED`（499，内部使用）用于日志与内部状态，**不**作为普通 HTTP 响应
或 SSE `error` 事件返回给前端。前端以 `done.finishReason === "cancelled"` 作为取消完成信号。

边界情况：

- 取消与 `done` 竞争：若取消到达时流已自然结束，服务端按“已结束”处理，`cancelled=false`，
  SSE 侧仍以原 `finishReason` 结束。
- 取消后客户端仍可能收到少量已在缓冲区中的 `delta`；客户端应在收到取消确认后停止拼接并
  以服务端消息状态为准。
- 取消不删除消息、不回滚已落库内容。

### 6.7 客户端断开处理

- 渲染进程调用 `AbortController.abort()` 或关闭窗口 → fetch 连接断开。
- 服务端 `SseEmitter.onCompletion` / `onError` 触发 → 取消上游请求（同 §6.6 步骤 1–2）。
- assistant 消息标记 `CANCELLED`，保留已生成内容；`ai_call_log` 记录状态。
- 客户端重连后可 `GET /chat/sessions/{id}/messages?afterSeq=<本地最大 seq>` 校正本地视图，
  以服务端 status 为准（`COMPLETED`/`CANCELLED`/`FAILED`）。
- 服务端不得因客户端断开而长期悬挂上游连接；取消必须在回调中立即执行。

### 6.8 finishReason 取值

| 值 | 触发 | assistant 消息状态 | 客户端展示 |
|---|---|---|---|
| `stop` | 模型自然结束 | `COMPLETED` | 正常完成 |
| `length` | 达到 `maxOutputTokens` 截断 | `COMPLETED` | 提示“回答被截断，可继续追问” |
| `cancelled` | 用户取消或客户端断开 | `CANCELLED` | 保留内容，停止 loading |
| `error` | 流内错误（通常伴随 `error` 事件） | `FAILED` | 展示错误与重试按钮，保留已生成内容 |

> 设计补充：正常路径以 done.finishReason 为结束依据；若客户端先收到 error 事件，
> 则以 error 为准（此时不应再期待 done）。

### 6.9 重试建议

| 场景 | 是否可重试 | 建议 |
|---|---|---|
| 流开始前 HTTP 错误（§5.8 表格） | 视错误码 | 401 → 重新握手；503 → 退避重试；409 重复 requestId → 换新 requestId；400/403/404/409 凭据类 → 不重试 |
| 已收到 `start` 但未收到任何 `delta` | 可 | 用**新 requestId** 重试；退避 500 ms / 1500 ms + 抖动；`error.retryable=false` 时不重试 |
| 已收到部分 `delta` | 不自动重试 | 保留已生成内容；提示用户手动重试或继续追问；避免重复内容 |
| 上游 429 | 可（未产生 delta） | 尊重 `Retry-After`（上限 10 s），否则指数退避 |
| 连接静默超时 | 可 | abort 后用新 requestId 重试；先查询消息状态避免重复展示 |
| 客户端已 abort | 不重试 | 用户主动取消，不再自动发起 |

关键约束：

- 重试必须使用**新的 requestId**（旧 ID 已被占用，复用会得到 409 `COMMON_CONFLICT`）。
- 服务端对上游的内部重试（≤2 次，退避 500 ms/1500 ms + 抖动）发生在“未产生任何 delta 且错误可重试”
  时，对客户端透明，不消耗额外 requestId。
- V0.1 **不支持** SSE 断点续传（无 Last-Event-ID / 事件缓存）；中途断流只能重试或补拉消息。

### 6.10 前端 fetch 解析要点（伪代码）

```text
// 伪代码：只描述解析流程，不是实现代码
function streamChat(payload, ui):
    controller = new AbortController()
    resp = await fetch(baseUrl + "/chat/completions", {
        method: "POST",
        headers: {
            "Content-Type": "application/json;charset=UTF-8",
            "X-ICP-Token": token,
            "Accept": "text/event-stream"
        },
        body: JSON.stringify(payload),
        signal: controller.signal
    })

    if (!resp.ok):
        // 流开始前的失败：统一 JSON 错误信封
        err = await resp.json()
        ui.showError(err.error.code, err.error.message)
        return

    reader = resp.body.getReader()
    decoder = new TextDecoder("utf-8")
    buffer = ""
    eventName = ""
    dataLines = []

    while (true):
        { value, done } = await reader.read()
        if (done):
            break
        // stream:true 处理跨 chunk 的多字节中文字符
        buffer += decoder.decode(value, { stream: true })

        // 按空行分帧（SSE 帧以 \n\n 结尾）
        while (buffer.indexOf("\n\n") >= 0):
            rawFrame = buffer.slice(0, buffer.indexOf("\n\n"))
            buffer = buffer.slice(buffer.indexOf("\n\n") + 2)
            handleFrame(rawFrame)
    flushRemaining()

    function handleFrame(raw):
        eventName = "message"     // 默认事件名
        dataLines = []
        for (line of raw.split("\n")):
            if (line == ""): continue
            if (line.startsWith(":")): continue          // 心跳 : ping
            if (line.startsWith("event:")):
                eventName = line.slice(6).trim()
            else if (line.startsWith("data:")):
                dataLines.push(line.slice(5).trimStart())
        if (dataLines.length == 0): return               // 纯注释帧
        try:
            data = JSON.parse(dataLines.join("\n"))
        catch:
            return                                       // 非 JSON 帧丢弃并记录
        switch (eventName):
            case "start":      ui.setMessageIds(data); ui.setStreaming(true); break
            case "delta":      ui.appendContent(data.content); break      // 50ms/24 字符批量 flush
            case "reasoning":  ui.appendReasoning(data.content); break
            case "usage":      ui.setUsage(data); break
            case "done":       ui.finish(data.finishReason, data.latencyMs); break
            case "error":      ui.showStreamError(data.code, data.message, data.retryable); break
            default:           return                    // 未知事件忽略（前向兼容）

    // 用户点击停止：
    function cancel():
        POST "/chat/requests/" + payload.requestId + "/cancel"
        controller.abort()
```

补充要点：

1. **不要用 `EventSource`**（ADR-007）：它不支持 POST/自定义头/AbortController。
2. 分帧必须以空行（`\n\n`）为准，不能按单行 `data:` 解析；一个事件可含多行 `data:`（`\n` 连接）。
3. `TextDecoder(..., {stream:true})` 必须开启，否则中文可能被 chunk 边界截断成乱码。
4. 注释行（`:` 开头）一律忽略；不要把它当作事件。
5. 增量 UI 更新要节流：正文按 50 ms 或 24 字符批量 flush；Markdown 渲染节流 80 ms（§10 前端基线）。
6. 渲染前必须 `DOMPurify.sanitize`（AI 输出不可信）；禁止渲染远程图片。
7. 组件卸载/切换会话时必须 `abort()` 并调用取消端点，避免后台继续消耗供应商配额。
8. 流结束后以 `done` 或 `error` 收尾；若两者都没收到就 EOF，按 `AI_STREAM_INTERRUPTED` 处理并查询消息状态。
9. 不依赖 HTTP 状态 200 判断业务成功：错误可能出现在 `error` 事件中。

### 6.11 非流式模式

`"stream": false` 时端点返回普通 JSON（§5.8 成功响应 B），特点：

- 不发 SSE 事件、不用 SSE 响应头；客户端按普通请求处理（超时建议 ≥ 300 s 上限）。
- 响应中 `data.message.status` 为终态（`COMPLETED`/`FAILED`）；失败时若尚未提交响应体则返回
  JSON 错误信封（错误码同 §5.8 流开始前表格）。
- 用量与耗时记录在 assistant 消息字段（`promptTokens`/`completionTokens`/`latencyMs`）及
  `ai_call_log` 中，但不单独返回 usage 对象。
- 该模式用于不支持流式的调用方或调试；产品主界面使用流式。

---
## 7. 典型调用序列

> 以下示例使用 `curl.exe`（Windows 下避免与 PowerShell `Invoke-WebRequest` 别名冲突），
> `<port>` 取运行时端口（默认 `18765`），`<token>` 取 preload 提供的令牌。
> 响应示例为节选，完整字段见 §5 对应端点。

### 7.1 创建会话 → 流式提问 → 查历史

**步骤 1：创建会话**

```powershell
curl.exe -s -X POST "http://127.0.0.1:<port>/api/v1/chat/sessions" `
  -H "X-ICP-Token: <token>" `
  -H "Content-Type: application/json;charset=UTF-8" `
  -d '{"title":"JVM 内存模型","scene":"QA","providerId":2,"modelKey":"deepseek-chat","promptCode":"QA_DEFAULT"}'
```

响应要点：`data.id`（示例为 `12`）作为后续提问的 `sessionId`。

```json
{
  "success": true,
  "data": {
    "id": 12,
    "title": "JVM 内存模型",
    "scene": "QA",
    "providerId": 2,
    "modelKey": "deepseek-chat",
    "promptCode": "QA_DEFAULT",
    "systemPrompt": null,
    "messageCount": 0,
    "pinned": false,
    "archived": false,
    "createdAt": "2026-11-30T01:02:03.456Z",
    "updatedAt": "2026-11-30T01:02:03.456Z",
    "lastMessageAt": null
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

**步骤 2：发起流式提问**

```powershell
curl.exe -N -X POST "http://127.0.0.1:<port>/api/v1/chat/completions" `
  -H "X-ICP-Token: <token>" `
  -H "Content-Type: application/json;charset=UTF-8" `
  -H "Accept: text/event-stream" `
  -d '{"requestId":"req_2f1c9a7e","sessionId":12,"question":"请解释 JVM 内存模型，并说明 volatile 的作用。","providerId":2,"modelKey":"deepseek-chat","scene":"QA","promptCode":"QA_DEFAULT","systemPrompt":null,"temperature":0.7,"maxOutputTokens":2048,"stream":true}'
```

流式输出（`-N` 关闭缓冲）：

```text
event: start
data: {"requestId":"req_2f1c9a7e","sessionId":12,"userMessageId":34,"assistantMessageId":35}

event: delta
data: {"content":"JVM"}

event: delta
data: {"content":" 内存模型"}

event: usage
data: {"promptTokens":123,"completionTokens":45,"totalTokens":168}

event: done
data: {"assistantMessageId":35,"finishReason":"stop","latencyMs":1234}
```

**步骤 3（可选）：中途取消**

```powershell
curl.exe -s -X POST "http://127.0.0.1:<port>/api/v1/chat/requests/req_2f1c9a7e/cancel" `
  -H "X-ICP-Token: <token>"
```

取消后流以 `done` + `finishReason=cancelled` 收尾，消息状态 `CANCELLED`。

**步骤 4：查看历史**

```powershell
# 会话列表（分页）
curl.exe -s "http://127.0.0.1:<port>/api/v1/chat/sessions?page=1&size=20&archived=false" `
  -H "X-ICP-Token: <token>"

# 消息列表（增量：只取 seq > 2 的消息）
curl.exe -s "http://127.0.0.1:<port>/api/v1/chat/sessions/12/messages?afterSeq=2" `
  -H "X-ICP-Token: <token>"
```

异常分支（常见）：

| 场景 | 响应 | 处理 |
|---|---|---|
| 未带令牌 | 401 `SECURITY_UNAUTHORIZED` | 重新从 preload 取令牌后重试 |
| 复用 requestId | 409 `COMMON_CONFLICT` | 生成新的 requestId 再发起 |
| 会话不存在 | 404 `COMMON_NOT_FOUND` | 刷新会话列表，回到问答页 |
| 供应商未配置 Key | 409 `CONFIG_KEY_UNAVAILABLE` | 跳转供应商页配置 Key |
| 流内上游超时 | SSE `event: error`（`retryable=true`） | 保留已生成内容，换新 requestId 重试 |

### 7.2 配置供应商 → 测试 → 同步模型

**步骤 1：查看供应商列表**

```powershell
curl.exe -s "http://127.0.0.1:<port>/api/v1/providers" -H "X-ICP-Token: <token>"
```

从响应中找到 `code=deepseek` 的 `id`（示例为 `2`），此时 `hasCredential=false`、`keyHint=null`。

**步骤 2：写入 API Key**

```powershell
curl.exe -s -X PUT "http://127.0.0.1:<port>/api/v1/providers/2" `
  -H "X-ICP-Token: <token>" `
  -H "Content-Type: application/json;charset=UTF-8" `
  -d '{"apiKey":"sk-example-a1b2"}'
```

响应要点：`hasCredential=true`、`keyHint="a1b2"`（仅末 4 位字符），**响应中不再出现明文 Key**。

也可以创建自定义 OpenAI 兼容供应商（适用于企业网关）：

```powershell
curl.exe -s -X POST "http://127.0.0.1:<port>/api/v1/providers" `
  -H "X-ICP-Token: <token>" `
  -H "Content-Type: application/json;charset=UTF-8" `
  -d '{"code":"my-gateway","name":"公司 LLM 网关","protocol":"OPENAI_COMPATIBLE","baseUrl":"https://llm.example.com/v1","apiKey":"sk-example-1234"}'
```

**步骤 3：连通性测试（不产生对话费用）**

```powershell
curl.exe -s -X POST "http://127.0.0.1:<port>/api/v1/providers/2/test" `
  -H "X-ICP-Token: <token>"
```

```json
{
  "success": true,
  "data": {
    "ok": true,
    "latencyMs": 312,
    "models": ["deepseek-chat", "deepseek-reasoner"]
  },
  "traceId": "0f3c2a7e-8f0e-4c3d-9c1e-2f7b6a5d4c3b"
}
```

失败时按错误码处理：401 Key 错误（`AI_PROVIDER_AUTH_FAILED`）→ 重新填 Key；
网络错误（`AI_PROVIDER_CONNECT_FAILED`）→ 检查 `baseUrl` 与网络。

**步骤 4：同步远端模型**

```powershell
curl.exe -s -X POST "http://127.0.0.1:<port>/api/v1/providers/2/models/sync" `
  -H "X-ICP-Token: <token>"
```

响应 `data.imported`（新增数）、`data.updated`（更新数）、`data.items`（同步后的模型列表）。
若供应商不支持模型列表（`AI_PROVIDER_BAD_RESPONSE`），改用手工新增：

```powershell
curl.exe -s -X POST "http://127.0.0.1:<port>/api/v1/providers/my-gateway/models" `
  -H "X-ICP-Token: <token>" `
  -H "Content-Type: application/json;charset=UTF-8" `
  -d '{"modelKey":"my-model-v1","displayName":"自定义模型 V1","supportsStream":true,"defaultTemperature":0.7}'
```

（注：手工新增使用供应商 `id`，示例中的 `my-gateway` 仅为说明 code，实际请求必须用数字 `id`。）

**步骤 5：选择模型（聚合列表）**

```powershell
curl.exe -s "http://127.0.0.1:<port>/api/v1/models?enabledOnly=true" `
  -H "X-ICP-Token: <token>"
```

**步骤 6（可选）：设置默认供应商/模型**

```powershell
curl.exe -s -X PUT "http://127.0.0.1:<port>/api/v1/settings" `
  -H "X-ICP-Token: <token>" `
  -H "Content-Type: application/json;charset=UTF-8" `
  -d '{"items":{"ai.defaultProviderId":"2","ai.defaultModelKey":"deepseek-chat"}}'
```

至此可回到 §7.1 发起流式问答。

---

## 8. 未来接口清单（规划中，V0.2+）

以下命名空间在 V0.1 **不实现**，前端不得调用；调用未注册路径按框架默认返回 404
（映射 `COMMON_NOT_FOUND`）。路径与字段为规划草案，最终以对应版本的设计基线为准。

| 命名空间 | 规划版本 | 规划用途 | 关联规划表 / 迁移 |
|---|---|---|---|
| `/knowledge/**` | V0.2+ | 个人面试知识库：文档上传、切片、检索（RAG） | `knowledge_document`、`knowledge_chunk`（`V3__knowledge_base.sql`，规划中） |
| `/interviews/**` | V0.2 | AI 模拟面试：创建模拟面试、轮次、题目、回答评估 | `mock_interview`、`interview_round`、`interview_question`、`answer_evaluation`（`V4__mock_interview.sql`，规划中） |
| `/written-tests/**` | V0.3 | AI 笔试训练：题目、作答、评分 | 规划中（表结构未定） |
| `/stats/**` | V0.2+ | 使用统计：调用量、token、时长等聚合 | 基于 `ai_call_log` 聚合（不新增表） |

规划中的端点数（仅为范围估计，**非契约**）：

- `/knowledge/**`：约 4–6 个（CRUD + 检索）。
- `/interviews/**`：约 8–10 个（会话/轮次/题目/评估）。
- `/written-tests/**`：约 4–6 个。
- `/stats/**`：约 2–3 个（按时间段聚合）。

V0.1 对未来的预留原则：

1. 现有端点路径与错误码不因未来接口而改变；新增命名空间不影响 `/api/v1` 既有契约。
2. 规划中的端点在实现前不写入共享类型（`packages/shared/src/api.ts`），避免“契约先行、实现缺失”。
3. 上述能力与产品红线无关：不含隐蔽截屏/OCR、不规避监考、不隐藏 AI 使用痕迹。

> 设计补充：V0.1 的导航与代码中不得出现上述未实现入口的“可用”状态；如需展示，应标注
> “规划中/敬请期待”并不可点击。

---

## 9. 版本策略与兼容性

### 9.1 API 版本

| 项目 | 策略 |
|---|---|
| 版本载体 | URL 前缀 `/api/v1` |
| 当前版本 | `v1`（产品 `0.1.0`） |
| 升级条件 | 仅**破坏性变更**升级到 `/api/v2`；新增端点/字段不升版本 |
| 产品版本关系 | API 版本与产品版本解耦：V0.x 系列共用 `/api/v1`，除非发生破坏性变更 |
| 双版本共存 | 若引入 v2，v1 需保留至少一个产品次版本周期（并给出迁移说明） |
| 客户端约束 | 渲染进程与服务端同包发布、版本一致；仍必须忽略未知字段以支持热修复式小版本差异 |

### 9.2 兼容性规则

允许（向后兼容，不升版本）：

- 新增可选请求字段（旧客户端不传则用默认值）。
- 响应新增字段（客户端必须忽略未知字段）。
- 新增端点（`/api/v1` 下）。
- 新增 SSE 事件名（客户端忽略未知事件名）。
- 修正错误 `message` 文案（`code` 不变）。
- 放宽校验（如扩大 `size` 上限）——需谨慎，并在 CHANGELOG 记录。

禁止（破坏性，必须升 `/api/v2` 或经 ADR 决策）：

- 删除/重命名已有端点、字段、事件名；改变字段类型或语义。
- 收紧既有校验导致旧客户端合法请求变非法（例如把 `size` 上限从 100 降到 50）。
- 改变错误码语义或删除错误码。
- 改变鉴权方式、令牌头名称、Base URL 结构。
- 改变 SSE 帧格式（`event:`/`data:` 语义、心跳形式）。

枚举与错误码的演进约束：

- 错误码为稳定枚举（基线 §7.4），**禁止随意新增**；新增必须走“改基线 + 登记 ADR + 同步文档 +
  前端文案表”的完整流程。
- `scene`/`protocol`/`finishReason` 等枚举在 V0.1 通过数据库 CHECK 约束固定；未来新增取值需要
  Flyway 迁移 + 客户端容忍未知值（展示为原始字符串而非崩溃）。

### 9.3 字段新增规则

1. 新增字段必须是**可选**（有默认值或允许 `null`），不得改变既有字段的类型与含义。
2. 服务端对新区段稳定返回（哪怕值为 `null`），客户端不得依赖“字段缺失”表达业务状态。
3. 客户端解析必须“宽松”：忽略未知字段、未知枚举值、未知 SSE 事件；对缺失字段使用安全默认。
4. 数据库新增列必须通过 Flyway 迁移（新版本迁移文件），并同步 DATABASE.md 列名与本文附录的
   camelCase 映射；SQLite 大改使用“建新表→复制→删旧表→改名”重建模式。
5. 请求侧新增字段必须向后兼容：旧客户端不传时行为与升级前一致。
6. 字段命名保持 camelCase 机械映射；不得引入与列名不一致的别名。
7. 删除字段仅在 `/api/v2` 进行，并提前一个版本在文档中标注 deprecated。

### 9.4 废弃流程

| 阶段 | 动作 |
|---|---|
| 宣布 | 在 CHANGELOG 与相关文档标注 `deprecated`（含替代方案与移除版本） |
| 过渡 | 至少保留一个产品次版本的可用期；服务端继续返回旧字段/端点 |
| 移除 | 仅在破坏性版本（`/api/v2`）中移除；同步更新本文、DATABASE.md、前端调用点 |
| 验证 | 移除前跑通冒烟脚本与 E2E 用例，确认无残留调用 |

### 9.5 兼容性验收要点

- 旧客户端（不含新字段）访问新服务端：所有端点行为不变。
- 新客户端（含新字段）访问旧服务端：新字段被忽略，不报错。
- SSE 客户端遇到未知事件名不崩溃、不中断流。
- 错误码/文案映射表未知 `code` 时有兜底文案。

---
## 10. 附录：公共模型字段表

以下字段表是 API 公共模型的权威定义；与 DATABASE.md 的列名按 §2.6 规则映射。
“来源列”标注数据库列名，标注“派生”的字段不落库、由服务端计算。

### A.1 Provider（供应商）

| 字段 | 类型 | 可空 | 来源列 | 说明 |
|---|---|---|---|---|
| `id` | integer | 否 | `id` | 主键 |
| `code` | string | 否 | `code` | 唯一业务码；创建后不可修改 |
| `name` | string | 否 | `name` | 展示名 |
| `protocol` | string | 否 | `protocol` | `OPENAI_COMPATIBLE`/`ANTHROPIC`/`GEMINI` |
| `baseUrl` | string | 否 | `base_url` | API 基址（不带尾部斜杠） |
| `keyHint` | string \| null | 是 | `key_hint` | 仅密钥末 4 位字符（如 `f3a9`，不含前缀）；无凭据时 `null` |
| `hasCredential` | boolean | 否 | 派生 | 是否存在可用凭据 |
| `extraHeaders` | object \| null | 是 | `extra_headers` | 附加请求头；TEXT 列透出为对象 |
| `enabled` | boolean | 否 | `enabled` | 是否启用 |
| `isBuiltin` | boolean | 否 | `is_builtin` | 是否内置供应商（来源标记，仍可编辑/删除） |
| `sortOrder` | integer | 否 | `sort_order` | 排序值，越小越靠前 |
| `modelCount` | integer | 否 | 派生 | 该供应商下的模型数量 |
| `createdAt` | string | 否 | `created_at` | UTC ISO-8601 |
| `updatedAt` | string | 否 | `updated_at` | UTC ISO-8601 |

**永不返回**：`apiKey` 明文、`credentialRef`（`credential_ref` 内部列）、凭据存储位置。

### A.2 Model（模型）

| 字段 | 类型 | 可空 | 来源列 | 说明 |
|---|---|---|---|---|
| `id` | integer | 否 | `id` | 主键 |
| `providerId` | integer | 否 | `provider_id` | 所属供应商 |
| `providerCode` | string | 否 | 派生 | 仅聚合列表（5.4.3）返回 |
| `providerName` | string | 否 | 派生 | 仅聚合列表返回 |
| `protocol` | string | 否 | 派生 | 仅聚合列表返回（供应商协议） |
| `modelKey` | string | 否 | `model_key` | 供应商侧模型标识；`UNIQUE(provider_id, model_key)` |
| `displayName` | string | 否 | `display_name` | 界面展示名 |
| `contextWindow` | integer \| null | 是 | `context_window` | 上下文窗口（token 数） |
| `maxOutputTokens` | integer \| null | 是 | `max_output_tokens` | 最大输出 token |
| `supportsStream` | boolean | 否 | `supports_stream` | 是否支持流式 |
| `supportsReasoning` | boolean | 否 | `supports_reasoning` | 是否支持思维链 |
| `defaultTemperature` | number | 否 | `default_temperature` | 默认温度（0–2） |
| `isDefault` | boolean | 否 | `is_default` | 是否供应商默认模型（同供应商互斥） |
| `enabled` | boolean | 否 | `enabled` | 是否启用 |
| `sortOrder` | integer | 否 | `sort_order` | 排序值 |
| `createdAt` | string | 否 | `created_at` | UTC ISO-8601 |
| `updatedAt` | string | 否 | `updated_at` | UTC ISO-8601 |

### A.3 PromptTemplate（提示词模板）

| 字段 | 类型 | 可空 | 来源列 | 说明 |
|---|---|---|---|---|
| `id` | integer | 否 | `id` | 主键 |
| `code` | string | 否 | `code` | 唯一业务码（如 `QA_DEFAULT`） |
| `name` | string | 否 | `name` | 展示名 |
| `scene` | string | 否 | `scene` | `QA`/`MOCK_INTERVIEW`/`WRITTEN_TEST` |
| `content` | string | 否 | `content` | 模板全文，含 `{{question}}`/`{{context}}`/`{{scene}}` |
| `variables` | string[] | 否 | `variables` | 变量名数组（TEXT 透出为数组） |
| `isBuiltin` | boolean | 否 | `is_builtin` | 是否内置 |
| `createdAt` | string | 否 | `created_at` | UTC ISO-8601 |
| `updatedAt` | string | 否 | `updated_at` | UTC ISO-8601 |

### A.4 Session（会话）

| 字段 | 类型 | 可空 | 来源列 | 说明 |
|---|---|---|---|---|
| `id` | integer | 否 | `id` | 主键 |
| `title` | string | 否 | `title` | 标题（默认“新会话”，可自动生成） |
| `scene` | string | 否 | `scene` | 场景枚举，默认 `QA` |
| `providerId` | integer \| null | 是 | `provider_id` | 供应商被删后置 `null` |
| `modelKey` | string \| null | 是 | `model_key` | 会话偏好模型 |
| `promptCode` | string \| null | 是 | `prompt_code` | 引用模板 code |
| `systemPrompt` | string \| null | 是 | `system_prompt` | 会话级系统提示词覆盖 |
| `messageCount` | integer | 否 | `message_count` | 消息条数快照 |
| `pinned` | boolean | 否 | `pinned` | 是否置顶 |
| `archived` | boolean | 否 | `archived` | 是否归档 |
| `createdAt` | string | 否 | `created_at` | UTC ISO-8601 |
| `updatedAt` | string | 否 | `updated_at` | UTC ISO-8601 |
| `lastMessageAt` | string \| null | 是 | `last_message_at` | 最近消息时间；无消息为 `null` |

### A.5 Message（消息）

| 字段 | 类型 | 可空 | 来源列 | 说明 |
|---|---|---|---|---|
| `id` | integer | 否 | `id` | 主键 |
| `sessionId` | integer | 否 | `session_id` | 所属会话 |
| `seq` | integer | 否 | `seq` | 会话内序号，从 1 递增 |
| `role` | string | 否 | `role` | `system`/`user`/`assistant`（小写） |
| `content` | string | 否 | `content` | 正文，可为空字符串 |
| `reasoningContent` | string \| null | 是 | `reasoning_content` | 思维链内容 |
| `status` | string | 否 | `status` | `PENDING`/`STREAMING`/`COMPLETED`/`FAILED`/`CANCELLED` |
| `providerId` | integer \| null | 是 | `provider_id` | 生成时使用的供应商快照 |
| `modelKey` | string \| null | 是 | `model_key` | 生成时使用的模型快照 |
| `promptTokens` | integer \| null | 是 | `prompt_tokens` | 输入 token |
| `completionTokens` | integer \| null | 是 | `completion_tokens` | 输出 token |
| `latencyMs` | integer \| null | 是 | `latency_ms` | 耗时（毫秒） |
| `errorCode` | string \| null | 是 | `error_code` | 失败时的稳定错误码 |
| `errorMessage` | string \| null | 是 | `error_message` | 失败信息（已脱敏） |
| `createdAt` | string | 否 | `created_at` | UTC ISO-8601 |

### A.6 PageResult（分页结果）

| 字段 | 类型 | 说明 |
|---|---|---|
| `items` | T[] | 当前页数据；无数据时为 `[]` |
| `total` | integer | 满足过滤条件的总条数 |
| `page` | integer | 当前页码（从 1 开始） |
| `size` | integer | 每页条数（1–100） |

### A.7 ApiError 与响应信封

失败响应的 `error` 对象（`ApiError`）：

| 字段 | 类型 | 说明 |
|---|---|---|
| `code` | string | 稳定错误码（§3.1） |
| `message` | string | 中文简述，不含上游原文与敏感信息 |
| `details` | object | 附加信息；无内容为 `{}`；校验失败含 `fields:[{field,message}]` |

信封结构：

| 形态 | 字段 | 说明 |
|---|---|---|
| 成功 | `success: true`、`data`、`traceId` | 不含 `error` |
| 失败 | `success: false`、`error{code,message,details}`、`traceId` | 不含 `data` |

### A.8 设置映射

`GET /settings` 的 `data` 是 `string → string` 的扁平映射（键表见 §5.2.1），不嵌套、不返回
`updatedAt`（设置项的更新时间由服务端内部维护，不透出）。所有值均为字符串；客户端负责按语义解析。

### A.9 SSE 事件 data 模型汇总

| 事件 | data 字段 | 说明 |
|---|---|---|
| `start` | `requestId`、`sessionId`、`userMessageId`、`assistantMessageId` | 流开始 |
| `delta` | `content` | 正文增量 |
| `reasoning` | `content` | 思维链增量 |
| `usage` | `promptTokens`、`completionTokens`、`totalTokens` | 用量（可选） |
| `done` | `assistantMessageId`、`finishReason`、`latencyMs` | 结束（含取消） |
| `error` | `code`、`message`、`retryable` | 流内失败（随后断流） |

### A.10 不通过 API 暴露的内部字段

| 表.列 | 原因 |
|---|---|
| `ai_provider.credential_ref` | 凭据内部引用，仅 CredentialService 使用 |
| `chat_session` 无 | 会话全部字段均透出（无敏感列） |
| `ai_call_log.*` | 调用日志仅供服务端排障，V0.1 无对应端点（未来 `/stats/**` 只做聚合） |
| 任意表的 API Key / 令牌 | 明文密钥只存在于用户输入、Java 内存与 Windows Credential Manager |

### 附录 C：设计补充索引

本文标注 `> 设计补充：` 的位置（供评审逐项确认，均不改变基线语义）：

| 序号 | 位置 | 补充内容摘要 |
|---|---|---|
| 1 | §1.2 | 请求体解析与非法 JSON 的统一转换 |
| 2 | §1.4 | CORS 预检不校验令牌 |
| 3 | §1.5 | SSE 用 requestId 关联日志 |
| 4 | §1.6 | 204 预检、Origin `null` 回显 |
| 5 | §2.2 | `DB_MIGRATION_FAILED` 无 HTTP 响应 |
| 6 | §2.4 | requestId 格式建议、无通用幂等头 |
| 7 | §2.5 | 无乐观锁、最后写入胜出、级联确认 |
| 8 | §2.7 | role 小写透出 |
| 9 | §3.2 | details 可空对象与脱敏边界 |
| 10 | §4.2 | 分组计数重叠说明 |
| 11 | §5.2.2 | 未登记设置键拒绝、原子更新 |
| 12 | §5.3.2 | `code` 规则、baseUrl 不强绑定协议 |
| 13 | §5.3.4 | `code` 不可改、`extraHeaders` 语义 |
| 14 | §5.3.5 | 删除顺序（先凭据后 DB）、内置供应商可删除 |
| 15 | §5.3.6 | 探测顺序与 `ok=false` 边界 |
| 16 | §5.3.7 | upsert 保留用户设置、只增不删 |
| 17 | §5.3.9 | `isDefault` 同供应商互斥 |
| 18 | §5.4.3 | 聚合列表不分页、派生字段 |
| 19 | §5.5 | 模板列表含 content、V0.1 无模板 CRUD |
| 20 | §5.6.1 | scene 仅保存不改变行为、自动标题 |
| 21 | §5.6.2 | 置顶优先排序、keyword 仅匹配标题 |
| 22 | §5.6.4 | `systemPrompt` 可写但 V0.1 无编辑入口 |
| 23 | §5.7.1 | 含 STREAMING 消息、按 status 渲染 |
| 24 | §5.7.2 | 清空后 messageCount 归零、seq 重置 |
| 25 | §5.9 | 取消幂等、不影响其他请求 |
| 26 | §5.10 | 仅主进程调用 |
| 27 | §6.2 | 无 `id:`/`retry:`、不支持断点续传 |
| 28 | §6.3 | start 必为首事件、未知事件容忍 |
| 29 | §6.4 | usage 不含估算标记 |
| 30 | §6.5 | 心跳与假死判定 |
| 31 | §6.8 | error 优先于 done |
| 32 | §8 | 规划入口不可点击 |

---

## 11. 验收自检清单

> 本清单为撰写人自检结果；评审人可逐项复核。全部为文档层面的可验证项。

### 11.1 事实来源一致性（基线 §7）

- [x] Base URL 为 `http://127.0.0.1:<port>/api/v1`，默认端口 18765，回退 18766–18774。
- [x] 鉴权头为 `X-ICP-Token`；仅 `GET /health` 公开；失败 401 `SECURITY_UNAUTHORIZED`；
      非本机 403 `SECURITY_FORBIDDEN`。
- [x] 统一响应信封与基线逐字一致：成功 `{success,data,traceId}`，
      失败 `{success,error{code,message,details},traceId}`。
- [x] 分页参数 `page`（1 起）/`size`（默认 20，最大 100）；响应 `{items,total,page,size}`。
- [x] SSE 响应头含 `Content-Type: text/event-stream;charset=UTF-8`、`Cache-Control: no-cache`、
      `X-Accel-Buffering: no`；心跳为每 15 s 的注释 `: ping`。
- [x] SSE 事件为 `start`/`delta`/`reasoning`/`usage`/`done`/`error`，事件名与基线完全一致；
      各事件 data 字段与基线 §7.3 示例一致。
- [x] `finishReason` 仅 `stop|length|cancelled|error`；取消发 `done(cancelled)`，消息 `CANCELLED`
      且保留已生成内容。
- [x] 流内错误只发 `error` 后立即结束，不再发 `done`；`error.retryable` 语义与基线一致。
- [x] 客户端断开 → 取消上游请求 + 消息 `CANCELLED`。
- [x] 错误码总表与基线 §7.4 完全一致（22 项，含 `OK`；无新增、无删减、HTTP 映射一致）。
- [x] 异常处理原则：业务异常 → `GlobalExceptionHandler`；上游原始报文不透传、需脱敏。
- [x] `POST /chat/completions` 请求体字段与基线 §7.2 逐字段一致（含 `requestId`、`sessionId`、
      `question`、`providerId`、`modelKey`、`scene`、`promptCode`、`systemPrompt`、`temperature`、
      `maxOutputTokens`、`stream`）。
- [x] `requestId` 必填且全局唯一，重复 → 409 `COMMON_CONFLICT`；`sessionId` 可空自动建会话
      （标题取问题前 30 字）；`providerId`+`modelKey` 必填且须启用、有凭据；
      `stream=false` 返回普通 JSON `{message:{...}}`。

### 11.2 端点覆盖完整性（基线 §7.1）

- [x] 26 个端点全部逐条覆盖；每个端点均含用途、方法与路径、请求头/路径参数/查询参数/请求体、
      成功响应示例、失败错误码、备注。
- [x] health 1 个；settings GET/PUT 2 个；
      供应商功能视角 10 个（含 `/providers/{id}/models`、`/providers/{id}/models/sync`、
      `/models?enabledOnly=true`）；模型视角 4 个；prompts 1 个；
      会话 6 个；消息 2 个；completions 1 个；cancel 1 个；admin/shutdown 1 个。
- [x] `/settings` PUT 使用 `{items:{key:value}}` 部分更新语义，并给出全量返回示例。
- [x] `/providers` 列表含模型数与 `hasCredential`/`keyHint`，明确永不含明文 Key。
- [x] `/providers` 创建/更新含 `apiKey`（可选/非空覆盖）与掩码返回说明。
- [x] `/providers/{id}/test` 返回 `{ok,latencyMs,models?}`，且说明不产生对话费用、优先走模型列表。
- [x] `/providers/{id}/models/sync` 返回 `{imported,updated,items}`。
- [x] `/chat/sessions` 列表支持 `page,size,keyword,archived`；消息列表支持 `afterSeq` 增量。
- [x] `/admin/shutdown` 由主进程在退出时调用，鉴权与其他端点一致。
- [x] 未来接口 `/knowledge/**`、`/interviews/**`、`/written-tests/**`、`/stats/**` 列为规划中
      （V0.2+），未虚构 V0.1 实现。

### 11.3 示例与字段映射

- [x] 所有 JSON 示例字段名为 camelCase，且与 DATABASE.md 列名映射一致：
      `modelKey`/`model_key`、`baseUrl`/`base_url`、`keyHint`/`key_hint`、
      `lastMessageAt`/`last_message_at`、`contextWindow`/`context_window`、
      `maxOutputTokens`/`max_output_tokens`、`isBuiltin`/`is_builtin`、`sortOrder`/`sort_order` 等。
- [x] 枚举取值表覆盖 scene/role/status/protocol/finishReason，取值与基线 §6/§7 一致。
- [x] 附录给出 Provider/Model/Session/Message/PageResult/ApiError 字段表（含可空性、来源列）。
- [x] 示例 JSON 语法合法（无注释、无尾逗号）；省略内容以文字说明而非破坏 JSON。
- [x] 未虚构“已实现/已测试/已上线”等完成状态；文档只声明契约。

### 11.4 安全与边界

- [x] 明确仅监听 `127.0.0.1`、CORS 白名单（`http://localhost:5173`、`Origin: null`）、
      其余拒绝（403）。
- [x] 明确 Key 不进入响应/日志/URL；GET 仅返回 `hasCredential`/`keyHint`。
- [x] 明确错误 message 脱敏，不透传上游原始报文。
- [x] 未写入任何产品红线功能（无隐藏窗口/规避监考/隐蔽截屏/OCR 等）。
- [x] 明确 SSE 客户端使用 fetch + ReadableStream（非 EventSource，ADR-007），
      且渲染 AI 输出前需 DOMPurify 清洗。

### 11.5 文档规范

- [x] 文档头含版本/日期/状态/事实来源/关联文档。
- [x] 未覆盖细节均以 `> 设计补充：...` 标注，并汇总在附录 C（32 条）。
- [x] 章节结构完整：基础信息、通用约定、错误码、端点详解、SSE 专章、调用序列、
      未来接口、版本策略、附录、验收自检清单。
- [x] 全文中文、无空话；可执行（curl 示例、伪代码、错误分支处理表）。
- [x] 全文行数满足交付要求（≥ 700 行）。
- [x] 未创建或修改本文档之外的任何文件；未写代码/测试/构建产物。

---

（文档完）
