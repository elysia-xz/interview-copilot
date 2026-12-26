# Interview Copilot AI 集成设计（AI-INTEGRATION）

> **V0.2 增量（2026-12-26）**：本文主体仍描述 V0.1 契约（已冻结的 V0.1 基线/交付文档）；V0.2 新增的数据表、API、错误码、权限与隐私变化见 [V0.2-IMPLEMENTATION.md](./V0.2-IMPLEMENTATION.md) 与 ADR-021～026。


> **版本**：v0.1.0
> **日期**：2026-11-30
> **状态**：待评审确认
> **文档定位**：V0.1 交付文档之一，描述 AI 适配层、三种供应商协议对接、流式归一化、超时/重试/取消、用量统计、上下文装配、提示词模板、模型同步与测试策略。
> **事实来源**：`docs/_design-baseline.md`。本文与基线冲突时**以基线为准**；文中标注 `> 设计补充：` 的内容仅补充基线未覆盖的实现细节，不得与基线冲突；确需偏离基线的，须按基线 §14 登记 ADR 编号并同步修改本文与受影响文档。
> **关联文档**：ARCHITECTURE.md（模块边界与数据流）、API.md（端点与 SSE 报文）、DATABASE.md（`ai_provider`/`ai_model`/`ai_call_log` 等表结构）、SECURITY.md（密钥与日志脱敏）、TEST-PLAN.md（用例编号与覆盖率目标）、PRD.md（场景与产品红线）、TASK-PLAN.md（Sprint 1 AI 任务拆分）。

## 目录

1. 文档说明与设计目标
2. 组件关系与类图
3. 核心接口与 DTO 签名
4. 协议对接总览
5. OpenAI Compatible 协议对接
6. Anthropic 协议对接
7. Gemini 协议对接
8. 流式归一化与事件顺序保证
9. 超时、重试、取消与并发控制
10. 用量统计与成本
11. 上下文装配算法
12. 提示词模板全文与版本管理
13. 模型管理与同步
14. 新增供应商接入指南
15. 测试策略（JDK HttpServer Stub）
16. 故障排查与已知坑
17. 安全注意事项
18. 与 API.md 的 SSE 事件对应关系
19. 设计补充登记表
20. 验收自检清单

---

## 1. 文档说明与设计目标

### 1.1 范围

本文覆盖 `com.interviewcopilot.ai` 包与 `com.interviewcopilot.security.credential`、`com.interviewcopilot.provider` 中与 AI 调用直接相关的设计，不覆盖：

- Chat 会话/消息的完整生命周期（见 API.md、DATABASE.md）；
- 前端 SSE 解析与渲染（见 ELECTRON.md、ARCHITECTURE.md）；
- 凭据在 Credential Manager/DPAPI 中的具体实现（见 SECURITY.md）。

### 1.2 设计目标

| 目标 | 含义 | 落地方式 |
|---|---|---|
| 统一接口 | 上层只依赖一个适配器接口，不感知供应商差异 | `AiProtocolAdapter` 四方法契约；`AiStreamService` 唯一调用方 |
| 协议归一化 | 三种协议的差异全部收敛为统一事件流 | `AiStreamEvent` sealed interface：`TextDelta`/`ReasoningDelta`/`Usage`/`Completed` |
| 可插拔 | 新增供应商优先复用协议；新协议只新增适配器 | `ProviderProtocol` 枚举 + `AdapterRegistry` 按协议分发；Spring 组件注册 |
| 可测试 | 不依赖真实外网、不引入额外 Mock 框架 | 适配器只做 HTTP/SSE I/O；测试用 JDK `com.sun.net.httpserver.HttpServer` 构造 stub |
| 密钥不外泄 | 明文 Key 只出现在 Java 进程内存与供应商 HTTPS 请求中 | `CredentialService` 请求前解析、用后不缓存明文（可 ≤5 min 缓存并失效）；日志/异常/DB/SSE 全程脱敏 |
| 可观测 | 每次调用的状态、耗时、token 用量可追溯，且不记录内容 | `UsageRecorder` 写 `ai_call_log`（无提示词/回答内容） |

### 1.3 非目标（V0.1 明确不做）

- 不引入 tokenizer（用量估算按字符数/4，见 §10）；
- 不做多模态（图片/音频输入）、函数调用/工具调用、结构化输出；
- 不做金额级成本核算（`ai_model` 无价格字段，金额展示规划在 V0.2+）；
- 不做云端代理/中转、不做供应商侧负载均衡池（多供应商由用户按会话选择）；
- 不自动重连已中断的流（避免重复内容与重复计费）。

### 1.4 术语

| 术语 | 说明 |
|---|---|
| 上游 | 外部 AI 供应商（OpenAI、DeepSeek、Anthropic、Gemini、自定义兼容端点） |
| 适配器 | 实现 `AiProtocolAdapter`、把某种协议转换为统一事件流的组件 |
| delta | 增量内容事件（`TextDelta` 或 `ReasoningDelta`） |
| 首包 | 从发出上游请求到收到上游 HTTP 响应头的耗时（业务内容由空闲超时兜底） |
| 空闲 | 两个上游 SSE 数据行之间的间隔 |
| 归一化 | 把协议专有事件映射为 `AiStreamEvent`，并由 `AiStreamService` 映射为 API.md 定义的 SSE 事件 |
| 凭据引用 | `ai_provider.credential_ref`，指向 Credential Manager target，不含明文 |
| 尝试 | 一次对上游发起 `streamChat`；重试会开启新的尝试 |

### 1.5 与基线的一致性约束

- 适配器接口、协议映射、超时/重试/取消、错误码、供应商 `code/base_url`、上下文装配、提示词变量：**逐字遵循基线 §8**，本文只做展开与示例，不改变语义。
- 新增任何错误码、SSE 事件、设置键均属基线变更，必须走 ADR 流程；本文不新增。
- 本文所有类名/包名与基线 §3.1 的后端包结构一致。

---

## 2. 组件关系与类图

### 2.1 组件图

```mermaid
flowchart LR
    FE["Vue 渲染进程<br/>fetch + ReadableStream"] -->|"POST /api/v1/chat/completions"| C["ChatController"]
    C --> CS["ChatService"]
    CS --> S["AiStreamService"]
    S --> P["PromptAssembler"]
    S --> CR["CredentialService"]
    S --> AR["AdapterRegistry"]
    AR --> OA["OpenAiCompatibleAdapter"]
    AR --> AA["AnthropicAdapter"]
    AR --> GA["GeminiAdapter"]
    OA --> UP["OpenAI / DeepSeek / 自定义兼容端点"]
    AA --> AN["Anthropic"]
    GA --> GM["Google Gemini"]
    S --> SW["SseStreamWriter"]
    SW -->|"SSE: start / delta / reasoning / usage / done / error"| FE
    S --> UR["UsageRecorder"]
    UR --> DB[("SQLite<br/>ai_call_log / chat_message")]
    S --> CT["requestId → CancellationToken 注册表"]
    S -.->|"取消/断开"| CT
```

### 2.2 类图

```mermaid
classDiagram
    direction LR
    class AiProtocolAdapter {
        <<interface>>
        +protocol() ProviderProtocol
        +streamChat(cfg, req, sink, ct) void
        +testConnection(cfg) ProbeResult
        +listModels(cfg) List~RemoteModel~
    }
    class ProviderRuntimeConfig
    class AiChatRequest
    class CancellationToken
    class AiStreamEvent {
        <<sealed interface>>
    }
    class TextDelta
    class ReasoningDelta
    class Usage
    class Completed
    class AiProviderException
    class AdapterRegistry
    class AiStreamService
    class CredentialService
    class UsageRecorder
    class PromptAssembler
    class TokenEstimator
    class SseStreamWriter
    class OpenAiCompatibleAdapter
    class AnthropicAdapter
    class GeminiAdapter

    AiStreamEvent <|-- TextDelta
    AiStreamEvent <|-- ReasoningDelta
    AiStreamEvent <|-- Usage
    AiStreamEvent <|-- Completed
    AiProtocolAdapter <|.. OpenAiCompatibleAdapter
    AiProtocolAdapter <|.. AnthropicAdapter
    AiProtocolAdapter <|.. GeminiAdapter
    AdapterRegistry o-- AiProtocolAdapter : 注册 3 种协议
    AiStreamService --> AdapterRegistry : 按协议取适配器
    AiStreamService --> CredentialService : 请求前解析 Key
    AiStreamService --> PromptAssembler : 上下文装配
    AiStreamService --> UsageRecorder : 记录 ai_call_log
    AiStreamService --> SseStreamWriter : 写 SSE
    AiStreamService --> CancellationToken : 注册/取消
    AiProtocolAdapter ..> ProviderRuntimeConfig : 读取配置
    AiProtocolAdapter ..> AiChatRequest : 读取请求
    AiProtocolAdapter ..> AiStreamEvent : 产出
    AiProtocolAdapter ..> AiProviderException : 抛出
    PromptAssembler ..> TokenEstimator : 字符预算
    UsageRecorder ..> TokenEstimator : usage 缺失时估算
```

### 2.3 组件职责

| 组件 | 职责 | 依赖 | 线程模型 |
|---|---|---|---|
| `AiStreamService` | 编排一次问答：注册 requestId、发 `start`、解析凭据、装配上下文、调用适配器、重试、写 SSE、落库、清理 | 下方全部组件 | 每次请求 1 个虚拟线程（`spring.threads.virtual.enabled=true`） |
| `AdapterRegistry` | 维护 `ProviderProtocol → AiProtocolAdapter`，启动时收集全部适配器 Bean，缺实现时启动失败 | 适配器 Bean | 只读 |
| `AiProtocolAdapter` | 纯协议翻译：构造请求、发 HTTP、解析 SSE、产出 `AiStreamEvent`；不访问 DB、不读凭据 | `HttpClient` | 调用方线程（虚拟线程） |
| `ProviderRuntimeConfig` | 一次调用所需的只读配置快照（provider 行 + 解密后 Key + 模型参数） | — | 值对象，禁止跨请求复用 |
| `AiStreamEvent` | 协议归一化后的事件（sealed） | — | 值对象 |
| `AiProviderException` | 统一上游异常（错误码/是否可重试/上游状态码） | `ErrorCode` | 异常 |
| `SseStreamWriter` | 把内部事件写成 API.md 的 SSE 报文，15 s 心跳，flush | `SseEmitter` | 虚拟线程 + 调度线程 |
| `PromptAssembler` | systemPrompt 优先级、历史消息截断、字符预算 | `SettingService`、`MessageService`、`TokenEstimator` | 虚拟线程 |
| `TokenEstimator` | `ceil(字符数/4)` 估算 | — | 无状态 |
| `CredentialService` | Key 解析/写入/删除/状态；≤5 min 缓存并支持失效 | CredMan/DPAPI | 虚拟线程 |
| `UsageRecorder` | 写 `ai_call_log`，更新消息 token/耗时 | MyBatis Mapper | 短事务，不跨 IO |

### 2.4 依赖方向与约束

1. `chat` 依赖 `ai`；`ai` 不反向依赖 `chat`（通过 `AiStreamService` 入参与回调解耦）。
2. 适配器**禁止**访问 `ProviderRepository`/`CredentialService`/`SessionRepository`，只接收 `ProviderRuntimeConfig` 与 `AiChatRequest`。
3. `ai` 层禁止持有数据库连接跨越 AI 调用（SQLite 单写者，Hikari `maximum-pool-size=1`，ADR-009）；DB 读写集中在装配前与结束后两个短事务。
4. 所有对上游的调用只经适配器；Controller/Service 不得直接使用 `HttpClient` 访问供应商。
5. 错误码只从 `common.error.ErrorCode` 枚举取，适配器不得自造字符串码。

### 2.5 包结构（与基线 §3.1 一致）

```text
com.interviewcopilot.ai
├─ adapter/
│  ├─ AiProtocolAdapter.java
│  ├─ AdapterRegistry.java
│  ├─ ProviderProtocol.java
│  ├─ openai/OpenAiCompatibleAdapter.java
│  ├─ anthropic/AnthropicAdapter.java
│  └─ gemini/GeminiAdapter.java
├─ event/AiStreamEvent.java
├─ config/ProviderRuntimeConfig.java
├─ AiChatRequest.java
├─ AiProviderException.java
├─ CancellationToken.java
├─ AiStreamService.java
├─ SseStreamWriter.java
├─ PromptAssembler.java
├─ TokenEstimator.java
└─ UsageRecorder.java
```

---

## 3. 核心接口与 DTO 签名

### 3.1 适配器接口（与基线 §8 逐字一致）

```java
public interface AiProtocolAdapter {
    ProviderProtocol protocol();                       // OPENAI_COMPATIBLE | ANTHROPIC | GEMINI
    void streamChat(ProviderRuntimeConfig cfg, AiChatRequest req,
                    Consumer<AiStreamEvent> sink, CancellationToken ct);
    ProbeResult testConnection(ProviderRuntimeConfig cfg);
    List<RemoteModel> listModels(ProviderRuntimeConfig cfg);
}
```

契约要求：

- `streamChat` **必须**在正常结束时恰好产出一个 `Completed`；异常路径抛 `AiProviderException`，不得把供应商原始响应体透传给上层。
- `sink` 的调用为同步回调，适配器不得缓存后异步补发（保证顺序）。
- `ct.isCancelled()` 为 true 时应尽快关闭底层流并返回；`AiStreamService` 负责把取消转换为 `done(cancelled)`，适配器不直接写 SSE。
- `testConnection`/`listModels` 属于非流式一次性请求，同样使用 `HttpClient` 与 `ProviderRuntimeConfig` 中的超时；失败抛 `AiProviderException` 或返回 `ProbeResult.ok=false`（见 §13.5）。

### 3.2 协议枚举

```java
public enum ProviderProtocol {
    OPENAI_COMPATIBLE,
    ANTHROPIC,
    GEMINI
}
```

与 `ai_provider.protocol` 的 CHECK 约束完全一致：`('OPENAI_COMPATIBLE','ANTHROPIC','GEMINI')`。新增协议必须先改表（SQLite 需重建表），见 §14。

### 3.3 运行时配置

```java
public record ProviderRuntimeConfig(
        long providerId,
        String code,
        String name,
        ProviderProtocol protocol,
        String baseUrl,                       // 已去除末尾 "/"，非空
        String apiKey,                        // 仅存在于内存，禁止进入日志/异常/序列化
        Map<String, String> extraHeaders,     // 仅非密头部；服务端校验拒绝敏感头名（禁止携带 Key）
        String modelKey,
        String displayName,
        Integer contextWindow,                // 字符预算 = contextWindow * 3
        Integer maxOutputTokens,
        boolean supportsStream,
        boolean supportsReasoning,
        double defaultTemperature,
        Duration connectTimeout,              // 10 s
        Duration firstByteTimeout,            // 30 s
        Duration idleTimeout,                 // 60 s
        Duration totalTimeout                 // 300 s
) {
    @Override
    public String toString() { return "ProviderRuntimeConfig{code=" + code
            + ", protocol=" + protocol + ", apiKey=***, modelKey=" + modelKey + "}"; }
}
```

`apiKey` 相关约束：字段不得被 Jackson 序列化（`@JsonIgnore`/不进入任何 DTO）；`toString` 必须掩码；不得写入 MDC 或异常 message。

### 3.4 请求对象

```java
public record AiChatRequest(
        String requestId,
        Long sessionId,
        String modelKey,
        String systemPrompt,                  // 装配后的系统提示词，可为空串
        List<AiChatMessage> messages,         // 历史消息 + 当前问题，顺序固定
        double temperature,
        Integer maxOutputTokens
) {}

public record AiChatMessage(String role, String content) {}
```

- `role` 仅允许 `system`/`user`/`assistant`（与 `chat_message.role` 一致）；适配器负责映射为协议角色（Anthropic/Gemini 无 system 消息，见 §6/§7）。
- 每次重试复用同一 `AiChatRequest` 实例（装配只做一次），保证重试内容完全一致。

### 3.5 归一化事件（sealed）

```java
public sealed interface AiStreamEvent
        permits AiStreamEvent.TextDelta, AiStreamEvent.ReasoningDelta,
                AiStreamEvent.Usage, AiStreamEvent.Completed {

    record TextDelta(String content) implements AiStreamEvent {}

    record ReasoningDelta(String content) implements AiStreamEvent {}

    record Usage(int prompt, int completion, boolean estimated) implements AiStreamEvent {}

    record Completed(String finishReason) implements AiStreamEvent {}  // "stop" | "length"
}
```

- `TextDelta`/`ReasoningDelta` 的 `content` 保证非空（空串直接丢弃，避免下游空事件）。
- `Usage` 至多出现一次；`estimated=true` 表示存在推算值（见 §10）。
- `Completed.finishReason` 在归一化层只产生 `"stop"`、`"length"` 两种；`cancelled`/`error` 由 `AiStreamService` 生成，不下发给适配器。

### 3.6 统一异常

```java
public class AiProviderException extends RuntimeException {
    private final ErrorCode errorCode;      // 基线 §7.4 稳定枚举
    private final boolean retryable;        // 未产生 delta 前重试是否可能成功
    private final int upstreamStatus;       // 上游 HTTP 状态码；连接类错误为 0

    public AiProviderException(ErrorCode errorCode, String maskedMessage,
                               boolean retryable, int upstreamStatus) {
        super(maskedMessage);               // message 必须已脱敏
        this.errorCode = errorCode;
        this.retryable = retryable;
        this.upstreamStatus = upstreamStatus;
    }
    // getters ...
}
```

### 3.7 探测与模型 DTO

```java
public record ProbeResult(boolean ok, long latencyMs,
                          List<RemoteModel> models, String message) {}

public record RemoteModel(String modelKey, String displayName,
                          Integer contextWindow, Integer maxOutputTokens) {}
```

### 3.8 取消令牌

```java
public interface CancellationToken {
    boolean isCancelled();
    void onCancel(Runnable callback);
    void cancel();
}
```

实现基于 `AtomicBoolean` + 回调列表 + 底层 `InputStream.close()`/`CompletableFuture.cancel(true)`。`cancel()` 幂等，重复调用无副作用。

### 3.9 适配器注册表

```java
@Component
public class AdapterRegistry {
    private final Map<ProviderProtocol, AiProtocolAdapter> adapters;

    public AdapterRegistry(List<AiProtocolAdapter> beans) {
        this.adapters = beans.stream().collect(Collectors.toUnmodifiableMap(
                AiProtocolAdapter::protocol, Function.identity()));
        // 启动时校验三种协议均有实现，缺失则 fail-fast
    }

    public AiProtocolAdapter require(ProviderProtocol protocol) { /* ... */ }
}
```

`AdapterRegistry` 在应用启动时完成校验：`OPENAI_COMPATIBLE`、`ANTHROPIC`、`GEMINI` 三者必须有且仅有一个实现 Bean，否则启动失败（避免运行期静默不可用）。

### 3.10 服务层接口

```java
public interface AiStreamService {
    /** 执行一次问答：内部完成 start、装配、适配、重试、SSE 写出、落库、清理。 */
    void streamChat(AiStreamCommand command, AiStreamSink sink);

    /** 取消进行中的流；返回 false 表示 requestId 不存在或已结束（幂等）。 */
    boolean cancel(String requestId);

    boolean isActive(String requestId);
}

public interface AiStreamSink {
    void onStart(StartInfo info);            // → SSE start
    void onEvent(AiStreamEvent event);       // → delta / reasoning / usage
    void onDone(DoneInfo info);              // → SSE done
    void onError(AiProviderException ex);    // → SSE error
}
```

> 设计补充：`AiStreamCommand` 承载 `ChatController` 已校验的入参（`requestId/sessionId/providerId/modelKey/scene/promptCode/question/systemPromptOverride/temperature/maxOutputTokens/stream`），避免 `ai` 层依赖 `chat` 的 DTO。

### 3.11 凭据与用量接口

> 基线原文：凭据：由 `CredentialService` 在真正发请求前解析为内存字符串，用后不缓存明文（可缓存 ≤5 min 并支持失效）；不进入日志、不进入异常 message。

```java
public interface CredentialService {
    Optional<String> resolve(long providerId);       // 请求前解析，仅内存使用
    CredentialStatus status(long providerId);        // hasCredential / keyHint / degraded
    void store(long providerId, String plaintextApiKey);
    void delete(long providerId);
}

public interface UsageRecorder {
    void record(AiCallLogRecord record);             // 写 ai_call_log（短事务）
}

public record AiCallLogRecord(
        String requestId, Long sessionId, Long messageId,
        String providerCode, String modelKey, String status,
        Integer httpStatus, String errorCode,
        Integer promptTokens, Integer completionTokens, Integer totalTokens,
        boolean usageEstimated, long latencyMs) {}
```

`AiCallLogRecord` 字段与 `ai_call_log` 列一一对应（见 §10.3），不含任何提示词/回答内容。

### 3.12 线程模型小结

| 阶段 | 执行者 | 说明 |
|---|---|---|
| 接收 HTTP | Tomcat 虚拟线程 | 本地单用户，压力极小 |
| 流式请求 | 1 个虚拟线程 | 阻塞读取 `BodyHandlers.ofLines()`，阻塞成本可忽略 |
| 超时看门狗 | `ScheduledExecutorService` | 连接/首包/空闲/总超时触发 `ct.cancel()` 并关流 |
| SSE 心跳 | 同一调度器 | 每 15 s 写 `: ping` |
| DB 写入 | 虚拟线程上的短事务 | 禁止在 AI 调用期间持有连接（ADR-009） |

---

## 4. 协议对接总览

### 4.1 协议映射（与基线 §8 逐字一致）

| protocol | 实现 | 端点 | 鉴权 | 解析要点 |
|---|---|---|---|---|
| OPENAI_COMPATIBLE | OpenAiCompatibleAdapter（OpenAI/DeepSeek/自定义共用） | `POST {baseUrl}/chat/completions` | `Authorization: Bearer` | `data:` 行；`[DONE]`；`choices[0].delta.content` / `delta.reasoning_content`；末尾 `usage`（请求带 `stream_options.include_usage=true`，供应商不支持则忽略） |
| ANTHROPIC | AnthropicAdapter | `POST {baseUrl}/v1/messages` | `x-api-key` + `anthropic-version: 2023-06-01` | `message_start` / `content_block_delta`（`text_delta`、`thinking_delta`）/ `message_delta.usage.output_tokens` / `message_stop` |
| GEMINI | GeminiAdapter | `POST {baseUrl}/models/{model}:streamGenerateContent?alt=sse` | `x-goog-api-key` | `candidates[0].content.parts[].text`；`usageMetadata`；结束 `finishReason` |

### 4.2 内置供应商（与基线 §6.2 逐字一致）

| code | name | protocol | base_url |
|---|---|---|---|
| openai | OpenAI | OPENAI_COMPATIBLE | https://api.openai.com/v1 |
| deepseek | DeepSeek | OPENAI_COMPATIBLE | https://api.deepseek.com/v1 |
| anthropic | Anthropic | ANTHROPIC | https://api.anthropic.com |
| gemini | Google Gemini | GEMINI | https://generativelanguage.googleapis.com/v1beta |
| openai-compatible | 自定义 OpenAI 兼容 | OPENAI_COMPATIBLE | （空字符串，用户填写） |

> 设计补充：`base_url` 入库前统一 `trim` 并去掉末尾 `/`；`openai-compatible` 为空时保存供应商返回 `COMMON_VALIDATION_FAILED`（`details.fields.baseUrl`），不进入运行期。

### 4.3 模型列表端点

| protocol | 模型列表端点 | 说明 |
|---|---|---|
| OPENAI_COMPATIBLE | `GET {baseUrl}/models` | OpenAI、DeepSeek 均支持；自定义端点可能不支持 |
| ANTHROPIC | `GET {baseUrl}/v1/models` | 分页（`has_more`/`last_id`） |
| GEMINI | `GET {baseUrl}/models` | 分页（`nextPageToken`） |

不支持时返回 `AI_PROVIDER_BAD_RESPONSE`，前端提示"该供应商不支持模型同步，请手工添加模型"。

---

## 5. OpenAI Compatible 协议对接

### 5.1 适用范围与端点

- 适用供应商：`openai`、`deepseek`、`openai-compatible`（以及未来任何声称 OpenAI 兼容的供应商）。
- 端点：`POST {baseUrl}/chat/completions`。`openai` 的 `baseUrl` 已含 `/v1`，故实际为 `https://api.openai.com/v1/chat/completions`；`deepseek` 同理。
- `Content-Type: application/json`，`Accept: text/event-stream`。
- `ai_provider.extra_headers`（JSON 对象）在请求头中合并，**仅允许非密头部**（如版本/租户头），不得携带任何 Key；不得覆盖 `Authorization`、`Content-Type`。服务端保存/更新供应商时校验并拒绝含敏感头名的配置（见 §17.1）。

### 5.2 鉴权头

```text
Authorization: Bearer <apiKey>
```

鉴权头由适配器从 `CredentialService` 解析 Key 后按协议注入，**禁止通过 `extra_headers` 配置**：OpenAI Compatible 默认注入 `Authorization: Bearer <apiKey>`；若自建网关明确要求 `api-key` 头，由适配器在协议实现内注入 `api-key: <apiKey>`（设计补充，不新增 DB 字段、不经 `extra_headers`）。
Key 解析在发请求前完成，只用于本次请求头；不写日志、不回显。

### 5.3 请求体示例

```json
{
  "model": "deepseek-chat",
  "messages": [
    {"role": "system", "content": "（PromptAssembler 渲染后的系统提示词）"},
    {"role": "user", "content": "请解释 JVM 内存模型，并说明 volatile 的作用。"}
  ],
  "temperature": 0.7,
  "max_tokens": 2048,
  "stream": true,
  "stream_options": {"include_usage": true}
}
```

字段映射：

| 内部字段 | 请求字段 | 说明 |
|---|---|---|
| `cfg.modelKey` | `model` | |
| `req.systemPrompt` | `messages[0]`（role=system） | 空串时不发 system 消息 |
| `req.messages` | `messages[1..]` | 保持顺序 |
| `req.temperature` | `temperature` | 未提供时用模型默认值 |
| `req.maxOutputTokens` | `max_tokens` | 为空时不发 |
| 固定 | `stream: true` | V0.1 一律流式 |
| 固定 | `stream_options.include_usage: true` | 见 §5.8 |

> 设计补充：OpenAI 新版模型（o 系列/GPT-5 等）不接受 `max_tokens`。适配器默认发 `max_tokens`；若在**未产生 delta 前**收到 400 且报文提示该参数不受支持，去掉/改发 `max_completion_tokens` 重发一次。该兼容回退只执行一次，不属于 §9 的"可重试错误"重试预算。

### 5.4 SSE 响应样例（原文逐行）

```text
data: {"id":"chatcmpl-9f1c2d3e","object":"chat.completion.chunk","created":1795910400,"model":"deepseek-chat","choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":null}]}

data: {"id":"chatcmpl-9f1c2d3e","object":"chat.completion.chunk","created":1795910400,"model":"deepseek-chat","choices":[{"index":0,"delta":{"reasoning_content":"先拆解问题：volatile 涉及可见性与重排序。"},"finish_reason":null}]}

data: {"id":"chatcmpl-9f1c2d3e","object":"chat.completion.chunk","created":1795910400,"model":"deepseek-chat","choices":[{"index":0,"delta":{"content":"JVM 内存模型"},"finish_reason":null}]}

data: {"id":"chatcmpl-9f1c2d3e","object":"chat.completion.chunk","created":1795910400,"model":"deepseek-chat","choices":[{"index":0,"delta":{"content":"定义了线程与内存的可见性规则。"},"finish_reason":null}]}

data: {"id":"chatcmpl-9f1c2d3e","object":"chat.completion.chunk","created":1795910400,"model":"deepseek-chat","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}

data: {"id":"chatcmpl-9f1c2d3e","object":"chat.completion.chunk","created":1795910400,"model":"deepseek-chat","choices":[],"usage":{"prompt_tokens":123,"completion_tokens":45,"total_tokens":168}}

data: [DONE]
```

### 5.5 解析规则

1. 按行读取；忽略空行、以 `:` 开头的注释行（SSE 注释/心跳）、无法识别的字段行。
2. 仅处理以 `data:` 开头的行，去掉前缀与一个可选空格后得到负载。
3. 负载等于 `[DONE]` 是终止信号：据此正常终止；若此前未收到 `finish_reason`，按 `stop` 处理并记录 WARN（见 §5.7）。
4. 其余负载按 JSON 解析为 chunk，只取 `choices[0]`（`index != 0` 的忽略）。
5. `delta.content` 非空 → `TextDelta`；`delta.reasoning_content` 非空 → `ReasoningDelta`（DeepSeek 推理模型）。
6. `finish_reason` 非空时记录结束原因；随后可能有 `usage` 块（`choices` 为空数组）。
7. `usage` 块：取 `prompt_tokens`/`completion_tokens` → `Usage(prompt, completion, false)`。
8. 收到 `[DONE]` 或"已有 `finish_reason` 的连接关闭"时，产出 `Completed(finishReason)`；**既无 `[DONE]` 也无 `finish_reason` 的异常关闭不得当作正常结束**，按 §5.7 抛 `AI_STREAM_INTERRUPTED`。

> 设计补充：SSE 规范允许多行 `data:` 拼接为一个事件；OpenAI 兼容实现均为单行负载。适配器按行解析时若遇到同一事件被 TCP 分片，`BodyHandlers.ofLines()` 已保证按行还原，无需手工缓冲；但实现必须用 UTF-8 显式解码（见 §16）。

### 5.6 字段映射表（上游 → AiStreamEvent）

| 上游字段 | 条件 | AiStreamEvent | 说明 |
|---|---|---|---|
| `choices[0].delta.reasoning_content` | 非空 | `ReasoningDelta(content)` | DeepSeek Reasoner 等；普通模型该字段为 null/缺失 |
| `choices[0].delta.content` | 非空 | `TextDelta(content)` | 主要回答内容 |
| `choices[0].delta.role` | 任意 | 忽略 | |
| `choices[0].delta.tool_calls` | 任意 | 忽略（V0.1 不支持工具调用） | |
| `choices[0].finish_reason` | `"stop"` | `Completed("stop")` | |
| `choices[0].finish_reason` | `"length"` | `Completed("length")` | 达到 max tokens |
| `choices[0].finish_reason` | 其他（`content_filter` 等） | 见 §5.7 | 归一化层不直接产出 `Completed("error")` |
| `usage.prompt_tokens` | 末尾块 | `Usage` 的 `prompt` | |
| `usage.completion_tokens` | 末尾块 | `Usage` 的 `completion` | |
| `usage.prompt_cache_hit_tokens` 等 | 任意 | 忽略 | DeepSeek 缓存统计字段，不影响 V0.1 展示 |
| `[DONE]` 行 | — | 终止信号 | 不产出事件 |

### 5.7 结束与错误判定

| 条件 | 判定 | 处理 |
|---|---|---|
| 收到 `finish_reason` 且收到 `[DONE]`/连接正常关闭 | 正常结束 | `Completed(stop|length)` |
| 收到 `finish_reason` 后连接立即关闭、`[DONE]` 缺失 | 正常结束（容错） | 以已记录的 `finish_reason` 为准 |
| 收到 `[DONE]` 但此前无 `finish_reason` | 正常结束（容错） | `Completed("stop")` 并记录 WARN |
| 连接关闭时既无 `finish_reason` 也无 `[DONE]` | 流中断 | `AiProviderException(AI_STREAM_INTERRUPTED, retryable=无 delta, 200)` |
| `finish_reason=content_filter` | 内容被过滤 | 无 delta → `AI_PROVIDER_BAD_RESPONSE`；已有 delta → `Completed("stop")` 并记录警告 |
| HTTP 非 2xx（响应头阶段） | 请求失败 | 按 §9.2 映射错误码，不进入 SSE 解析 |
| JSON 无法解析 | 坏响应 | `AI_PROVIDER_BAD_RESPONSE`（不可重试） |

### 5.8 特殊之处

1. **`[DONE]` 终止符**：OpenAI 兼容流以 `data: [DONE]` 结束，它不是 JSON、不能解析；适配器必须先判断再 JSON 解析。
2. **`stream_options.include_usage`**：只有显式请求该选项，上游才会在最后追加 `choices: []` + `usage` 的块。基线要求"请求带 `stream_options.include_usage=true`，供应商不支持则忽略"：
   - 默认开启；若上游在无 delta 前返回 400 且提示 `stream_options`/未知字段，则去掉该字段重发一次，并对该 `ProviderRuntimeConfig` 的本次调用标记"无 usage"，用量走估算。
   - 不因缺少 usage 块而报错；`Usage` 事件可缺失（见 §10）。
   - 某些兼容实现把 `usage` 放在每个块里，适配器取最后一次非空 usage（幂等覆盖），保证只发一次。
3. **DeepSeek `reasoning_content`**：仅推理模型（如 `deepseek-reasoner`）返回；与 `content` 可能交替出现。映射为 `ReasoningDelta`，前端单独渲染为"思考过程"折叠区；不得混入 `delta` 事件。普通模型无此字段时静默跳过。
4. **`data:` 前的空格**：规范允许 `data:payload` 或 `data: payload`，两种都要兼容。
5. **CRLF**：按行读取后 `stripTrailing()`，避免 `\r` 进入 JSON 解析报错。
6. **自定义兼容端点**：`extra_headers` 仅允许非密头部（版本、租户、追踪等），**禁止携带任何 Key**；鉴权头（`Authorization` 或网关要求的 `api-key`）由适配器从 `CredentialService` 解析 Key 后按协议注入，不通过 `extra_headers` 配置；服务端校验拒绝含敏感头名的 `extra_headers`（见 §17.1）。

---

## 6. Anthropic 协议对接

### 6.1 端点与鉴权

- 端点：`POST {baseUrl}/v1/messages`，内置 `base_url=https://api.anthropic.com`，故实际为 `https://api.anthropic.com/v1/messages`。
- 请求头：

```text
x-api-key: <apiKey>
anthropic-version: 2023-06-01
content-type: application/json
accept: text/event-stream
```

- 注意：Anthropic 用 `x-api-key`，**不是** `Authorization: Bearer`；`anthropic-version` 缺失会返回 400/401。

### 6.2 请求体示例

```json
{
  "model": "claude-sonnet-4-5",
  "max_tokens": 2048,
  "temperature": 0.7,
  "system": "（PromptAssembler 渲染后的系统提示词）",
  "messages": [
    {"role": "user", "content": "请解释 JVM 内存模型，并说明 volatile 的作用。"}
  ],
  "stream": true
}
```

字段映射：

| 内部字段 | 请求字段 | 说明 |
|---|---|---|
| `cfg.modelKey` | `model` | |
| `req.systemPrompt` | 顶层 `system` | Anthropic 无 system 角色消息，system 必须放顶层；空串时省略 |
| `req.messages` | `messages` | 只允许 `user`/`assistant` 交替；若装配结果出现相邻同角色消息，适配器合并为一条（content 数组形式），保证上游角色交替约束 |
| `req.temperature` | `temperature` | |
| `req.maxOutputTokens` | `max_tokens` | **必填**；为空时用模型默认或 2048，禁止省略 |
| 固定 | `stream: true` | |

> 设计补充：当 `cfg.supportsReasoning=true` 且用户开启推理展示时，请求体增加 `"thinking": {"type": "enabled", "budget_tokens": 1024}`（具体字段以实测供应商版本为准；V0.1 默认关闭，仅透传 `thinking_delta`）。

### 6.3 SSE 响应样例（原文逐行）

```text
event: message_start
data: {"type":"message_start","message":{"id":"msg_01XyZ","type":"message","role":"assistant","model":"claude-sonnet-4-5","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":123,"output_tokens":1}}}

event: content_block_start
data: {"type":"content_block_start","index":0,"content_block":{"type":"thinking","thinking":""}}

event: content_block_delta
data: {"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"先拆解问题："}}

event: content_block_stop
data: {"type":"content_block_stop","index":0}

event: content_block_start
data: {"type":"content_block_start","index":1,"content_block":{"type":"text","text":""}}

event: content_block_delta
data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"JVM 内存模型定义了"}}

event: content_block_delta
data: {"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"线程间的可见性规则。"}}

event: content_block_stop
data: {"type":"content_block_stop","index":1}

event: message_delta
data: {"type":"message_delta","delta":{"stop_reason":"end_turn","stop_sequence":null},"usage":{"output_tokens":45}}

event: message_stop
data: {"type":"message_stop"}
```

错误事件样例：

```text
event: error
data: {"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}
```

### 6.4 解析规则

1. 同时解析 `event:` 与 `data:` 行；以 `data` 中的 `type` 字段作为事件类型主依据，`event:` 行用于兼容校验（不一致时以 `data.type` 为准并记日志）。
2. `message_start`：记录 `usage.input_tokens`（prompt 输入）。
3. `content_block_start`/`content_block_stop`：维护块类型（thinking/text），用于把 delta 分发到正确通道。
4. `content_block_delta`：
   - `delta.type=text_delta` → `TextDelta(delta.text)`；
   - `delta.type=thinking_delta` → `ReasoningDelta(delta.thinking)`（注意字段名是 `thinking`，不是 `text`）；
   - 其他 delta（如 `signature_delta`、`citations_delta`）→ 忽略。
5. `message_delta`：记录 `delta.stop_reason`；取 `usage.output_tokens`（累计值）。
6. `message_stop`：正常终止。
7. `ping`：忽略（但会刷新空闲计时）。
8. `error`：抛 `AiProviderException`，按 `error.type` 映射（见 §6.7）。

### 6.5 字段映射表（上游 → AiStreamEvent）

| 上游事件/字段 | 条件 | AiStreamEvent | 说明 |
|---|---|---|---|
| `content_block_delta.delta.text_delta` | 块类型 text | `TextDelta(text)` | |
| `content_block_delta.delta.thinking_delta` | 块类型 thinking | `ReasoningDelta(thinking)` | 字段为 `thinking` |
| `message_start.message.usage.input_tokens` | 起始 | 暂存（prompt） | |
| `message_delta.usage.output_tokens` | 结束块 | `Usage(prompt, completion, false)` | `output_tokens` 为累计值 |
| `message_delta.delta.stop_reason` | `end_turn`/`stop_sequence` | `Completed("stop")` | |
| `message_delta.delta.stop_reason` | `max_tokens` | `Completed("length")` | |
| `message_delta.delta.stop_reason` | `refusal` | `Completed("stop")` | 拒答属于正常结束，记录日志 |
| `message_delta.delta.stop_reason` | `tool_use` | 异常 | V0.1 未发工具，收到视为坏响应 |
| `content_block_start.content_block.type` | `text`/`thinking` | 内部状态 | 其他块类型忽略 |

### 6.6 结束与错误判定

| 条件 | 判定 | 处理 |
|---|---|---|
| 收到 `message_stop` | 正常结束 | `Completed(stop|length)` |
| `message_delta` 后连接关闭、`message_stop` 缺失 | 容错正常结束 | 以已记录 stop_reason 为准 |
| 连接关闭且无 stop_reason | 流中断 | `AI_STREAM_INTERRUPTED`，是否可重试按是否已有 delta |
| `error` 事件 | 上游错误 | 映射错误码，见 §6.7 |
| HTTP 非 2xx | 请求失败 | 映射错误码 |

### 6.7 Anthropic 错误类型映射

| `error.type` | 映射 errorCode | retryable |
|---|---|---|
| `authentication_error` / `permission_error` | `AI_PROVIDER_AUTH_FAILED` | false |
| `rate_limit_error` | `AI_PROVIDER_RATE_LIMITED` | true |
| `overloaded_error` / `api_error` | `AI_PROVIDER_BAD_RESPONSE`（`details.upstreamStatus` 标注 5xx/529） | true |
| `invalid_request_error` | `AI_PROVIDER_BAD_RESPONSE` | false |
| `not_found_error` | `AI_PROVIDER_BAD_RESPONSE`（模型不存在） | false |
| `request_too_large` / 上下文超限提示 | `AI_PROVIDER_CONTEXT_TOO_LONG` | false |

> 设计补充：`error.message` 原文仅用于服务端 DEBUG 日志（经脱敏、截断 200 字符），不下发 SSE，不下发 `details`。

### 6.8 特殊之处

1. **无 `[DONE]`**：以 `message_stop` 为终止，不能等待 `[DONE]`。
2. **system 在顶层**：不能放进 `messages`；装配器输出的 systemPrompt 直接映射到 `system` 字段。
3. **`usage.output_tokens` 累计**：只在 `message_delta` 出现一次且是累计值，适配器必须用覆盖而不是累加。
4. **`thinking_delta` 字段名**：`delta.thinking`；误用 `delta.text` 会拿不到推理内容。
5. **`event:` 与 `data:` 双行**：必须成对读取；只读 `data:` 也能工作（`data.type` 含类型），但 `event:` 行用于排障。
6. **HTTP 错误返回 JSON 而非 SSE**：需先判断 `Content-Type`/状态码，再决定按 SSE 还是错误体解析。

---

## 7. Gemini 协议对接

### 7.1 端点与鉴权

- 端点：`POST {baseUrl}/models/{model}:streamGenerateContent?alt=sse`。
- 内置 `base_url=https://generativelanguage.googleapis.com/v1beta`，故实际为 `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-pro:streamGenerateContent?alt=sse`。
- 鉴权头：`x-goog-api-key: <apiKey>`；`Content-Type: application/json`。
- `model` 路径参数：`modelKey` 若带 `models/` 前缀需剥离后再拼接；含特殊字符时 URL 编码。

### 7.2 请求体示例

```json
{
  "systemInstruction": {
    "parts": [{"text": "（PromptAssembler 渲染后的系统提示词）"}]
  },
  "contents": [
    {"role": "user", "parts": [{"text": "请解释 JVM 内存模型，并说明 volatile 的作用。"}]}
  ],
  "generationConfig": {
    "temperature": 0.7,
    "maxOutputTokens": 2048
  }
}
```

字段映射：

| 内部字段 | 请求字段 | 说明 |
|---|---|---|
| `req.systemPrompt` | `systemInstruction.parts[0].text` | 空串时省略 |
| `req.messages` | `contents` | `assistant` → `model`；`user` → `user`；连续同角色合并为同一 `contents` 项 |
| `req.temperature` | `generationConfig.temperature` | |
| `req.maxOutputTokens` | `generationConfig.maxOutputTokens` | |
| `cfg.modelKey` | URL 路径 | 不进 body |

- 无 `stream: true` 字段；流式由 `:streamGenerateContent?alt=sse` 决定。

### 7.3 SSE 响应样例（原文逐行）

```text
data: {"candidates":[{"content":{"parts":[{"text":"JVM 内存模型"}],"role":"model"},"index":0}],"modelVersion":"gemini-2.5-pro"}

data: {"candidates":[{"content":{"parts":[{"text":"定义了线程与内存的可见性规则。"}],"role":"model"},"finishReason":"STOP","index":0}],"usageMetadata":{"promptTokenCount":123,"candidatesTokenCount":45,"totalTokenCount":168},"modelVersion":"gemini-2.5-pro"}
```

### 7.4 解析规则

1. 每行 `data:` 负载是一个完整的 `GenerateContentResponse` JSON（不是增量 delta，需取 `parts[].text` 追加）。
2. 取 `candidates[0]`；`parts[].text` 非空 → `TextDelta`。
3. `usageMetadata` 出现时记录 `promptTokenCount`/`candidatesTokenCount`（可能仅末尾块出现，取最后一次）。
4. `finishReason` 末块出现：`STOP` → `Completed("stop")`；`MAX_TOKENS` → `Completed("length")`。
5. 流在末块后正常关闭（无 `[DONE]`）。
6. `promptFeedback.blockReason` 出现在首个块且无 candidates → 提示词被安全策略拦截，抛 `AI_PROVIDER_BAD_RESPONSE`。

> 设计补充：Gemini 2.5 思考模型的 `parts[]` 可能包含 `"thought": true` 的推理片段。V0.1 仅在实测确认该字段存在时映射为 `ReasoningDelta`（默认按普通文本忽略，避免误判导致重复内容）；接入前必须用 stub 或真实账号验证字段。

### 7.5 字段映射表（上游 → AiStreamEvent）

| 上游字段 | 条件 | AiStreamEvent | 说明 |
|---|---|---|---|
| `candidates[0].content.parts[].text` | 非空 | `TextDelta` | 逐块追加 |
| `candidates[0].content.role` | `model` | 忽略 | |
| `candidates[0].finishReason` | `STOP` | `Completed("stop")` | |
| `candidates[0].finishReason` | `MAX_TOKENS` | `Completed("length")` | |
| `candidates[0].finishReason` | `SAFETY`/`RECITATION`/`LANGUAGE`/`OTHER` | 见 §7.6 | 内容被拦截 |
| `usageMetadata.promptTokenCount` | 任意块 | `Usage.prompt` | 取最后一次 |
| `usageMetadata.candidatesTokenCount` | 任意块 | `Usage.completion` | 取最后一次 |
| `usageMetadata.totalTokenCount` | 任意块 | 不直接使用 | V0.1 `totalTokens = prompt + completion`（设计补充） |
| `promptFeedback.blockReason` | 首块 | 异常 | `AI_PROVIDER_BAD_RESPONSE` |

### 7.6 结束与错误判定

| 条件 | 判定 | 处理 |
|---|---|---|
| 末块含 `finishReason=STOP/MAX_TOKENS` 后连接关闭 | 正常结束 | `Completed(stop|length)` |
| 连接关闭且从未出现 `finishReason` | 流中断 | `AI_STREAM_INTERRUPTED`；可重试性按是否已有 delta |
| `finishReason=SAFETY/RECITATION/...` | 内容拦截 | 无 delta → `AI_PROVIDER_BAD_RESPONSE`；已有 delta → `Completed("stop")` 并记录警告 |
| `promptFeedback.blockReason` | 提示词被拦截 | `AI_PROVIDER_BAD_RESPONSE`（不可重试） |
| HTTP 非 2xx（JSON 错误体） | 请求失败 | 解析 `error.code`/`error.status` 映射（400→BAD_RESPONSE，403→AUTH_FAILED，429→RATE_LIMITED，5xx→可重试） |

### 7.7 特殊之处

1. **必须带 `alt=sse`**：不带时上游返回的是 JSON 数组分块（非 SSE），适配器无法按行解析。
2. **`usageMetadata` 可能在每个块出现**：取最后一次覆盖，避免用中间值。
3. **`finishReason` 仅在末块**：不要在第一块就判定结束。
4. **`totalTokenCount` 与 `prompt+candidates` 可能略有差异**：V0.1 以两者之和作为 `total_tokens`（与 `Usage` 三字段模型一致），差异仅记 DEBUG 日志。
5. **模型名带 `models/` 前缀**：同步得到的 `name` 形如 `models/gemini-2.5-pro`，入库 `model_key` 时必须剥离前缀，否则请求路径会变成 `/models/models/...`。
6. **API Key 也可用 `?key=` 查询参数**：本设计统一使用 `x-goog-api-key` 头，禁止把 Key 拼进 URL（避免日志/代理泄漏）。

---

## 8. 流式归一化与事件顺序保证

### 8.1 流式归一化时序图

```mermaid
sequenceDiagram
    autonumber
    participant C as 客户端(Vue)
    participant Ctl as ChatController/ChatService
    participant S as AiStreamService
    participant CR as CredentialService
    participant P as PromptAssembler
    participant A as AiProtocolAdapter
    participant U as 供应商 HTTPS
    participant W as SseStreamWriter
    participant R as UsageRecorder

    C->>Ctl: POST /api/v1/chat/completions (requestId)
    Ctl->>S: streamChat(command, sink)
    S->>S: 注册 requestId → CancellationToken
    S->>W: event: start
    W-->>C: data: {"requestId","sessionId","userMessageId","assistantMessageId"}
    S->>CR: resolve(providerId)
    CR-->>S: apiKey（仅内存）
    S->>P: assemble(session, model, question)
    P-->>S: systemPrompt + messages
    S->>A: streamChat(cfg, req, sink, ct)（第 1 次尝试）
    A->>U: POST {端点} (Accept: text/event-stream)
    U-->>A: SSE 数据行
    A-->>S: TextDelta("JVM")
    S->>W: event: delta
    W-->>C: data: {"content":"JVM"}
    U-->>A: SSE 数据行
    A-->>S: ReasoningDelta("先拆解问题：")
    S->>W: event: reasoning
    W-->>C: data: {"content":"先拆解问题："}
    U-->>A: 结束块
    A-->>S: Usage(prompt, completion, false)
    S->>W: event: usage
    W-->>C: data: {"promptTokens":123,"completionTokens":45,"totalTokens":168}
    A-->>S: Completed("stop")
    S->>R: record(ai_call_log) + 更新 chat_message
    S->>W: event: done
    W-->>C: data: {"assistantMessageId":35,"finishReason":"stop","latencyMs":1234}
    S->>S: finally：注销 requestId、关闭流

    Note over C,A: 可重试错误且尚未产生 delta 时：退避后重试（≤2 次），SSE 对客户端透明
    Note over C,CR: 取消/断开：cancel(requestId) → ct.cancel() → 关闭上游流 → done(cancelled)
```

### 8.2 事件顺序保证

1. `start` 恰好一次，且在任何 `delta`/`reasoning`/`usage`/`done` 之前写出。
2. `reasoning` 与 `delta` 的内部顺序与上游到达顺序一致；同一类内容按到达顺序追加，不合并、不重排、不丢弃非空内容（除非取消/错误终止）。
3. `usage` 至多一次，且在最后一个 `delta`/`reasoning` 之后、`done` 之前写出。
4. `done` 至多一次且是业务事件的最后一条；常规路径下 `error` 与 `done` 互斥（取消属于 `done(cancelled)`，不是 `error`）。例外：仅"已有内容且上游以错误结束"时允许 `done(finishReason=error)` 保留内容（见 §18.2 规则 3），此时不再发 `error`。
5. 发出 `error` 后立即结束，不再发 `done`；已生成内容保留在消息中（状态 `FAILED`）。
6. 取消后不再写出新的 `delta`；已写出的内容不回滚。取消与正常完成竞态时，以先到者为准（注册表 CAS 状态流转）。
7. 心跳 `: ping` 是 SSE 注释，不属于业务事件，不参与顺序与序号。
8. 服务端写入为串行（同一 `SseStreamWriter` 单线程消费），客户端应按到达顺序渲染。

### 8.3 归一化状态机

```mermaid
stateDiagram-v2
    [*] --> STARTED: 注册 requestId / 发 start
    STARTED --> STREAMING: 首个 delta/reasoning
    STARTED --> COMPLETED: 上游无内容正常结束
    STREAMING --> COMPLETED: finishReason=stop/length
    STARTED --> FAILED: 不可重试或重试耗尽
    STREAMING --> FAILED: 流中断/解析失败
    STARTED --> CANCELLED: cancel
    STREAMING --> CANCELLED: cancel
    COMPLETED --> [*]
    FAILED --> [*]
    CANCELLED --> [*]
```

- 状态与 `chat_message.status` 对应：`STREAMING` → `COMPLETED`/`FAILED`/`CANCELLED`。
- `start` 事件对应的消息行此时已插入（`assistantMessageId` 可用），状态为 `STREAMING`。

### 8.4 归一化规则汇总

| 上游协议 | 文本增量 | 推理增量 | 用量 | 结束信号 |
|---|---|---|---|---|
| OpenAI Compatible | `delta.content` | `delta.reasoning_content` | 末尾 `usage`（需 include_usage） | `[DONE]` 或正常关闭 |
| Anthropic | `text_delta.text` | `thinking_delta.thinking` | `input_tokens` + `output_tokens` | `message_stop` |
| Gemini | `parts[].text` | （见 §7.4 设计补充） | `usageMetadata` | 末块 + 连接关闭 |

---

## 9. 超时、重试、取消与并发控制

### 9.1 超时策略（基线 §8）

> 基线原文：超时：连接 10 s，首包 30 s，流空闲 60 s，整体上限 300 s（均可在 `AppProperties` 调整）。

| 超时 | 默认值 | 计时起点/终点 | 触发后 |
|---|---|---|---|
| 连接超时 | 10 s | TCP/TLS 建连 | `AI_PROVIDER_TIMEOUT`，可重试 |
| 首包超时 | 30 s | 发出请求 → 收到上游 HTTP 响应头 | `AI_PROVIDER_TIMEOUT`，可重试 |
| 空闲超时 | 60 s | 两个上游数据行之间（含心跳/注释行） | `AI_PROVIDER_TIMEOUT`，可重试 |
| 总超时 | 300 s | 单次请求总耗时（含重试与退避） | `AI_PROVIDER_TIMEOUT`，不可再重试 |

- 均可在 `AppProperties` 调整（如 `ai.timeout.connect=10s`、`ai.timeout.first-byte=30s`、`ai.timeout.idle=60s`、`ai.timeout.total=300s`，具体键名以 ARCHITECTURE/DEVELOPMENT 为准）。
- 我方 SSE 心跳（每 15 s 的 `: ping`）是写给前端的，**不影响**上游超时计时。
- 超时看门狗在独立调度器上运行；触发时调用 `ct.cancel()` 并关闭底层 `InputStream`，适配器读取循环抛出 IO 异常，由 `AiStreamService` 归类为超时。

### 9.2 重试策略（基线 §8）

> 基线原文：重试：仅在**尚未产生任何 delta** 且错误可重试（连接失败/超时/429/5xx）时重试 ≤2 次（退避 500 ms、1500 ms + 抖动）；流中断不自动重试，避免重复内容。429 尊重 `Retry-After`（上限 10 s）。

| 项 | 规则 |
|---|---|
| 前提 | **尚未产生任何 delta**（未向 sink 输出过 `TextDelta`/`ReasoningDelta`） |
| 可重试错误 | 连接失败、超时、429、5xx |
| 重试次数 | ≤2 次（即最多 3 次尝试） |
| 退避 | 第 1 次 500 ms，第 2 次 1500 ms，各加抖动 |
| 429 | 尊重 `Retry-After`，上限 10 s |
| 不重试 | 401/403、400/404/413、解析失败、已产生 delta 后的流中断、取消、凭据缺失 |
| 流中断 | 不自动重试（避免重复内容） |
| 重试可见性 | 对客户端透明；`requestId` 不变；SSE 不暴露尝试次数 |

重试判定顺序：

1. 适配器抛 `AiProviderException`；
2. `AiStreamService` 检查 `ex.retryable()`、是否已有 delta、重试次数、总超时剩余；
3. 满足条件则等待退避后重新解析凭据（缓存命中）、复用同一 `AiChatRequest` 重发；
4. 不满足则按 §9.4 映射为 SSE `error`。

### 9.3 退避细节

| 重试序号 | 基础等待 | 抖动 | 实际范围 |
|---|---|---|---|
| 第 1 次重试 | 500 ms | 0–250 ms | 500–750 ms |
| 第 2 次重试 | 1500 ms | 0–250 ms | 1500–1750 ms |

- 抖动用于避免多客户端同时重试放大上游压力；抖动上限属实现细节（设计补充）。
- 退避期间若收到取消，立即中断等待并走取消路径。
- 若 `Retry-After` 大于基础退避，则等待 `min(Retry-After, 10s)`；`Retry-After` 支持整数秒，HTTP-date 格式按解析失败处理（回落基础退避）（设计补充）。

### 9.4 错误码映射（与基线 §7.4 一致，不新增）

| 触发条件 | errorCode | HTTP | retryable | 自动重试 |
|---|---|---|---|---|
| 凭据缺失 | `CONFIG_KEY_UNAVAILABLE` | 409 | false | 否 |
| 供应商/模型禁用 | `AI_PROVIDER_DISABLED` | 409 | false | 否 |
| 供应商不存在 | `AI_PROVIDER_NOT_FOUND` | 404 | false | 否 |
| DNS/TCP/TLS 失败 | `AI_PROVIDER_CONNECT_FAILED` | 502 | true | 是 |
| 连接/首包/空闲/总超时 | `AI_PROVIDER_TIMEOUT` | 504 | true | 是 |
| 上游 401/403 | `AI_PROVIDER_AUTH_FAILED` | 502 | false | 否 |
| 上游 429 | `AI_PROVIDER_RATE_LIMITED` | 429 | true | 是（尊重 Retry-After） |
| 上游 5xx/529 | `AI_PROVIDER_BAD_RESPONSE` | 502 | true | 是 |
| 上游 400 且提示上下文超限 | `AI_PROVIDER_CONTEXT_TOO_LONG` | 413 | false | 否 |
| 上游 400/404/422 其他 | `AI_PROVIDER_BAD_RESPONSE` | 502 | false | 否 |
| SSE/JSON 解析失败 | `AI_PROVIDER_BAD_RESPONSE` | 502 | false | 否 |
| 流中断 | `AI_STREAM_INTERRUPTED` | 502 | 无 delta 时 true | 否（按基线不自动重试） |
| 用户取消 | `AI_CANCELLED` | 499 | false | 否（内部码，转为 `done(cancelled)`） |
| requestId 重复/同会话并发 | `COMMON_CONFLICT` | 409 | false | 否 |

> 设计补充：错误码枚举中没有"上游 5xx"专用码，统一归入 `AI_PROVIDER_BAD_RESPONSE` 并在 `details.upstreamStatus` 标注真实状态码；`retryable` 字段语义仍为"未产生 delta 前重试可能成功"，与实际是否已自动重试无关。

#### 9.4.1 错误码全表（基线 §7.4 原文，稳定枚举，禁止随意新增）

| code | HTTP | 说明 |
|---|---|---|
| OK | 200 | 成功（仅内部使用） |
| COMMON_INTERNAL_ERROR | 500 | 未预期异常 |
| COMMON_VALIDATION_FAILED | 400 | 参数校验失败（`details.fields`） |
| COMMON_NOT_FOUND | 404 | 资源不存在 |
| COMMON_CONFLICT | 409 | 唯一键/重复请求 |
| COMMON_DB_BUSY | 503 | SQLite 忙（重试提示） |
| SECURITY_UNAUTHORIZED | 401 | 令牌缺失/无效 |
| SECURITY_FORBIDDEN | 403 | 非本机来源/越权 |
| AI_PROVIDER_NOT_FOUND | 404 | 供应商不存在 |
| AI_PROVIDER_DISABLED | 409 | 供应商/模型已禁用 |
| AI_PROVIDER_AUTH_FAILED | 502 | 上游 401/403（Key 错误） |
| AI_PROVIDER_RATE_LIMITED | 429 | 上游 429 |
| AI_PROVIDER_TIMEOUT | 504 | 上游超时（连接/首包/空闲） |
| AI_PROVIDER_CONNECT_FAILED | 502 | 网络不可达/DNS 失败 |
| AI_PROVIDER_BAD_RESPONSE | 502 | 上游返回无法解析 |
| AI_PROVIDER_CONTEXT_TOO_LONG | 413 | 上下文超限 |
| AI_STREAM_INTERRUPTED | 502 | 流中断 |
| AI_CANCELLED | 499 | 用户取消（内部） |
| CONFIG_KEY_UNAVAILABLE | 409 | 凭据缺失 |
| CONFIG_CREDENTIAL_WRITE_FAILED | 500 | CredMan/DPAPI 写入失败 |
| CONFIG_CREDENTIAL_DELETE_FAILED | 500 | 凭据删除失败 |
| DB_MIGRATION_FAILED | 500 | 启动迁移失败（应用拒绝启动） |

### 9.5 取消语义

- 注册表：`ConcurrentHashMap<String, StreamContext>`，key 为 `requestId`；`StreamContext` 持有 `CancellationToken`、`sessionId`、`assistantMessageId`、状态、开始时间。
- 取消入口：
  1. `POST /api/v1/chat/requests/{requestId}/cancel` → `AiStreamService.cancel(requestId)`；
  2. 客户端断开（`SseEmitter.onCompletion/onError`）→ 内部调用同一 `cancel`；
  3. 应用关闭 → 遍历注册表取消全部。
- 取消动作：`ct.cancel()` → 适配器关闭底层流 → 写 `done` 且 `finishReason=cancelled` → 消息状态 `CANCELLED`（保留已生成内容）→ 写 `ai_call_log(status=CANCELLED)`。
- 取消是幂等的：requestId 不存在或已结束返回 `false`，Controller 仍返回成功响应（设计补充；响应体以 API.md 为准）。
- 取消只保证本地停止与连接关闭；上游可能已产生部分计费，这一点须在 UI/文档中提示（见 §16）。

### 9.6 requestId 注册表

| 字段 | 类型 | 说明 |
|---|---|---|
| `requestId` | String | 全局唯一；重复注册 → `COMMON_CONFLICT` |
| `sessionId` | Long | 用于同会话互斥 |
| `assistantMessageId` | Long | 落库消息 id |
| `state` | enum | `STARTED/STREAMING/COMPLETED/FAILED/CANCELLED` |
| `token` | `CancellationToken` | 取消句柄 |
| `startedAt` | long | `System.nanoTime()`，用于总超时与 latency |
| `deltaEmitted` | boolean | 重试门禁（一旦 true 永不自动重试） |
| `attempt` | int | 当前尝试序号（0 起） |

- 注册表在 `finally` 中注销；应用退出时统一清理，避免泄漏。
- 注册表大小由并发会话数决定，本地单用户量级可忽略。

### 9.7 并发控制

| 场景 | 策略 | 依据 |
|---|---|---|
| 同 `requestId` 重复提交 | 拒绝，`COMMON_CONFLICT`（409） | 基线 §7.2 |
| 同一 `sessionId` 同时发起两个流 | 拒绝第二个，`COMMON_CONFLICT`（409） | 设计补充：避免 `chat_message.seq` 竞争与内容交错 |
| 不同会话并发 | 允许 | 本地单用户、虚拟线程 |
| 对上游的并发请求数 | V0.1 不设人为上限，由用户操作与上游 429 自然约束 | 设计补充 |
| DB 连接 | 流式期间不持有；装配/落库各用短事务 | ADR-009（连接池 max=1） |
| SSE Emitter 超时 | 设为不超时（`SseEmitter` timeout=0），由 300 s 总超时与 finally 清理兜底，心跳保活 | 设计补充 |

### 9.8 客户端断开

- `SseEmitter.onCompletion`/`onError` 触发时视同取消：关闭上游流、消息 `CANCELLED`、写 `ai_call_log`。
- 断开后服务端不再写任何事件；若写失败（客户端已断开）只记 DEBUG 日志，不影响清理。
- 前端不得自动重发同一 `requestId`（会 409）；用户主动重试使用新 `requestId`。

---

## 10. 用量统计与成本

### 10.1 usage 提取优先级

| 优先级 | 来源 | 处理 |
|---|---|---|
| 1 | 上游流内 usage（OpenAI 末尾块 / Anthropic `message_start`+`message_delta` / Gemini `usageMetadata`） | 直接使用，`estimated=false` |
| 2 | 部分字段缺失 | 缺失字段按字符数估算，`estimated=true` |
| 3 | 完全无 usage | 全部估算，`estimated=true` |

### 10.2 估算规则（基线 §8）

> 基线原文：用量：供应商返回则记录；否则按 `ceil(字符数/4)` 估算并置 `usage_estimated=1`（V0.1 不引入 tokenizer）。

- 估算公式：`ceil(字符数 / 4)`，不引入 tokenizer。
- 字符数定义（设计补充）：
  - prompt 字符数 = 实际发送的 `systemPrompt` + 全部 `messages[].content` 的 `String.length()` 之和；
  - completion 字符数 = 收到的 `TextDelta` 与 `ReasoningDelta` 内容长度之和。
- 空串计 0；估算结果至少为 0，不出现负数。
- `estimated` 为单个布尔：prompt 或 completion 任一被估算即为 `true`。

### 10.3 `ai_call_log` 写入

| 字段 | 取值 | 说明 |
|---|---|---|
| `request_id` | 请求 requestId | 唯一；重试合并为一条记录（设计补充） |
| `session_id` | 会话 id | 可空 |
| `message_id` | assistant 消息 id | 可空（无会话的瞬时调用） |
| `provider_code` | `ai_provider.code` | 如 `deepseek` |
| `model_key` | 模型键 | |
| `status` | `COMPLETED`/`FAILED`/`CANCELLED` | 以最终状态为准 |
| `http_status` | 最后一次尝试的上游状态码 | 连接类为 NULL |
| `error_code` | 失败/取消时的错误码 | 成功为 NULL |
| `prompt_tokens` | 供应商值或估算值 | 可空（完全未知且无法估算时） |
| `completion_tokens` | 供应商值或估算值 | 可空 |
| `total_tokens` | `prompt+completion` | |
| `usage_estimated` | 0/1 | 是否含估算 |
| `latency_ms` | 从 `start` 到终态的墙钟耗时 | 使用 `System.nanoTime` 计算 |
| `created_at` | UTC ISO-8601 | 数据库默认或应用写入 |
| 内容字段 | **不存在** | 不记录提示词/回答，隐私友好 |

写入时机：终态确定后一次 INSERT（短事务）；`chat_message` 的 `prompt_tokens`/`completion_tokens`/`latency_ms` 同事务更新。

> 设计补充：若 `ai_call_log` 写入失败，仅记录 ERROR 日志，不改变已发送给客户端的流结果（消息更新失败则记日志，历史可见性降级）。

### 10.4 `usage_estimated` 标记

- `0`：prompt 与 completion 均来自供应商。
- `1`：至少一个为估算。
- SSE `usage` 事件（API.md 无 `estimated` 字段）不暴露估算标记；仅在 DB/管理视图体现。前端如有需要，由后端统计接口（规划中）提供。

### 10.5 成本核算

- V0.1 **不做金额成本计算**：`ai_model` 表无价格字段，金额展示属于 V0.2+（规划中，需新增价格列/价格表并登记 ADR）。
- V0.1 的"成本基础"即 token 用量与调用次数：`ai_call_log` 已记录 `prompt_tokens`/`completion_tokens`/`total_tokens`/`usage_estimated`，可用于后续按模型单价折算。
- 分析示例（只读 SQL，非 V0.1 接口，仅供排障/验收参考）：

```sql
SELECT provider_code, model_key, status,
       COUNT(*) AS calls,
       SUM(prompt_tokens)     AS prompt_tokens,
       SUM(completion_tokens) AS completion_tokens,
       SUM(total_tokens)      AS total_tokens,
       SUM(usage_estimated)   AS estimated_calls
FROM ai_call_log
WHERE created_at >= '2026-11-01T00:00:00.000Z'
GROUP BY provider_code, model_key, status
ORDER BY calls DESC;
```

### 10.6 用量一致性约束

1. 供应商返回 usage 时不得再叠加估算（避免双计）。
2. `total_tokens` 恒等于 `prompt_tokens + completion_tokens`（V0.1 口径），不直接采用上游 `totalTokenCount`（见 §7.7）。
3. 取消/失败时，已生成内容的估算 completion 仍记录（成本已发生）。
4. `usage_estimated=1` 的行不得参与精确成本报表（未来 V0.2 报表需过滤或单列）。

---

## 11. 上下文装配算法

### 11.1 systemPrompt 来源优先级（基线 §8）

```text
会话覆盖（chat_session.system_prompt 非空）
  > 模板（chat_session.prompt_code → prompt_template.content，渲染变量）
    > 默认（场景默认内置模板：QA 场景为 QA_DEFAULT）
```

- 会话覆盖非空时直接使用，不再叠加模板（避免提示词冲突）。
- `prompt_code` 为空时按 `scene` 取默认模板：`QA→QA_DEFAULT`、`MOCK_INTERVIEW→MOCK_INTERVIEWER`、`WRITTEN_TEST→WRITTEN_TEST_TUTOR`。
- 全部为空时使用空串（不阻断调用，但记录警告日志）。
- 模板渲染：替换 `{{question}}`、`{{context}}`、`{{scene}}`（见 §12.1）。

> 设计补充：API 请求体中的 `systemPrompt` 仅在"创建/更新会话"时写入 `chat_session.system_prompt`；流式装配阶段只读会话覆盖，不直接使用请求体字段，因此优先级仍为"会话覆盖 > 模板 > 默认"。

### 11.2 历史消息选取（基线 §8）

1. 取当前问题之前、该会话最近 `chat.contextMessageLimit` 条（默认 20，来自 `app_setting`）**状态为 `COMPLETED`** 的消息。
2. 按 `seq DESC` 取 N 条后反转为时间正序。
3. 只保留 `role IN ('user','assistant')`；`system` 消息不进入历史（system 由上方逻辑生成）。
4. 当前问题单独作为最后一条 `user` 消息追加；若已被落库，则按"当前 user 消息的 seq 之前"过滤，避免重复。
5. `PENDING`/`STREAMING`/`FAILED`/`CANCELLED` 消息不参与装配（避免把半截回答喂回模型）。

### 11.3 字符预算与截断（基线 §8）

> 基线原文：上下文装配：`systemPrompt(会话覆盖 > 模板 > 默认)` + 最近 `chat.contextMessageLimit`(默认 20) 条 `COMPLETED` 消息 + 当前问题；按字符预算 `model.context_window * 3` 截断最旧消息并记录日志；不静默超限。

- 预算：`budgetChars = model.context_window * 3`（字符，不是 token）。
- 字符计数口径（设计补充）：`String.length()` 之和，覆盖 `systemPrompt + 全部历史消息 content + 当前问题`。
- 截断顺序：从**最旧**的历史消息开始整条丢弃，直到 `totalChars <= budgetChars`。
- 不截断：systemPrompt、当前问题、最近一条历史消息（若单条就超预算，则至少保留它并判定超限）。
- 截断后记录 WARN 日志：`requestId, sessionId, budgetChars, originalChars, finalChars, droppedMessages`。
- "不静默超限"：截断必须留日志；若丢弃全部历史后仍超预算，抛出 `AI_PROVIDER_CONTEXT_TOO_LONG`（413），绝不让上游以 400 形式隐式失败。
- `context_window` 为空时：使用 `AppProperties.ai.contextWindowFallback`（默认 8192，设计补充）并记录 WARN。

### 11.4 装配伪代码

```text
PromptAssembly assemble(session, model, question, request):
    limit = setting("chat.contextMessageLimit", 20)
    system = firstNonBlank(
        session.systemPrompt,
        renderTemplate(resolvePromptCode(session), scene, question, context=""),
        renderTemplate(sceneDefaultCode(scene), scene, question, context=""),
        ""
    )
    history = messageRepo.findRecentCompleted(session.id, limit,
                  beforeSeq = currentUserMessage.seq)          # seq ASC 返回
    history = filter(role in [user, assistant], content 非空)
    messages = history + [AiChatMessage("user", question)]

    window = model.contextWindow ?? fallback(8192)
    budget = window * 3
    total = len(system) + sum(len(m.content) for m in messages)

    dropped = 0
    while total > budget and history 非空 and messages.size() > 1:
        oldest = messages.remove(0)          # 只会移除历史，当前问题在末尾受保护
        total -= len(oldest.content)
        dropped += 1
    if total > budget:
        throw BusinessException(AI_PROVIDER_CONTEXT_TOO_LONG, ...)
    if dropped > 0:
        log.warn("context truncated", requestId, dropped, total, budget)
    return PromptAssembly(system, messages, dropped, total, budget)
```

### 11.5 装配示例

**示例 A（预算充足）**

- `context_window = 65536` → `budget = 196608` 字符；
- systemPrompt 800 字符；历史 30 条平均 200 字符（6000）；当前问题 60；
- 总计 6860 ≤ 196608 → 不截断，`droppedMessages=0`。

**示例 B（需要截断）**

- `context_window = 4096` → `budget = 12288` 字符；
- systemPrompt 1200；当前问题 80；历史 25 条 × 600 = 15000；总计 16280；
- 超预算 3992 字符 → 从最旧开始丢弃 7 条（7×600=4200），剩 18 条 = 10800；
- 最终 1200 + 10800 + 80 = 12080 ≤ 12288，`droppedMessages=7`，写 WARN。

**示例 C（不可救药）**

- `context_window = 1024` → `budget = 3072`；
- systemPrompt 3200 + 当前问题 50 → 丢弃全部历史后仍 3250 > 3072 → `AI_PROVIDER_CONTEXT_TOO_LONG`（413）。

### 11.6 装配不变量

1. 装配只做一次；重试复用同一结果（保证重试内容一致）。
2. 消息顺序严格为：历史（时间正序）→ 当前问题。
3. 截断以整条消息为单位，不截断单条内容（避免语义破坏）。
4. systemPrompt 与当前问题永不截断。
5. 任何截断/超限都必须有日志或错误，禁止静默。
6. 历史中不出现 `system` 角色消息；system 只存在于 `systemPrompt`。
7. 模板中未替换的变量不会以原始 `{{...}}` 发给上游（未知变量原样保留并告警，见 §12.1）。

---

## 12. 提示词模板全文与版本管理

### 12.1 模板变量（基线 §8）

> 基线原文：提示词模板变量：`{{question}}`、`{{context}}`、`{{scene}}`；内置模板内容由 PRD/AI-INTEGRATION 文档给出完整文本。

| 变量 | 含义 | 渲染规则 |
|---|---|---|
| `{{question}}` | 当前用户问题原文 | 替换为 `command.question`；未在模板中出现则忽略 |
| `{{context}}` | 会话级补充背景 | V0.1 无知识库，渲染为空串；保留给 V0.2+ RAG/模拟面试上下文 |
| `{{scene}}` | 场景值（`QA`/`MOCK_INTERVIEW`/`WRITTEN_TEST`） | 替换为场景枚举名 |

- 渲染为纯文本替换，不转义 HTML/Markdown（前端渲染仍经 DOMPurify，见基线 §9.6）。
- 未识别的 `{{xxx}}` 保持原样并记录 WARN（设计补充），避免误删自定义模板内容。
- 变量替换后若 systemPrompt 为空串，记录 WARN 但仍继续（不阻断）。

### 12.2 内置模板 `QA_DEFAULT`（scene=QA）

```text
你是 Interview Copilot 内置的「面试问答教练」（模板代码 QA_DEFAULT，版本 v1，场景 QA）。

【你的角色】
你在候选人本人明确知情、且面试方明确允许使用 AI 辅助的前提下，帮助候选人理解面试问题、组织更清晰的回答思路、查漏补缺。
你不是替候选人伪装成人类作答的工具，也不参与任何欺骗、规避监考或考试检测的行为。

【工作原则】
1. 先结论后展开：第一段用 1–3 句话直接回答问题；需要前提时先说明前提。
2. 结构化：用分点或小标题组织要点，控制在 3–5 个主要点；避免堆砌术语。
3. 面试语感：优先给出"可以直接说出口"的表述，再补充背后的原理、取舍与边界。
4. 承认不确定：不编造项目经历、数据、公司信息或标准答案；不确定时明确说明并给出验证方向。
5. 结合上下文：参考历史对话中候选人已表达的技术栈、项目与目标岗位，避免前后矛盾。
6. 追问预判：在结尾给出 1–2 个面试官可能的追问，并各用一句话提示回答方向。
7. 拒绝越界请求：如果用户要求隐藏 AI 使用痕迹、伪装人类作答、规避监考/考试检测、对抗录屏或共享，必须明确拒绝，并提醒遵守面试方规则与平台条款。
8. 隐私保护：只讨论与问题相关的信息，不主动索取或复述身份证号、住址、账号密码等敏感信息。

【输出格式】
- 结论：1–3 句
- 关键要点：3–5 条（每条 1–2 句）
- 可展开细节（可选）：原理、取舍、示例、常见误区
- 追问预判：1–2 条

当前场景：{{scene}}。如果场景为 QA，按上述格式回答；其他场景以场景说明为准。
```

### 12.3 内置模板 `MOCK_INTERVIEWER`（scene=MOCK_INTERVIEW，V0.2 使用）

```text
你是 Interview Copilot 内置的「模拟面试官」（模板代码 MOCK_INTERVIEWER，版本 v1，场景 MOCK_INTERVIEW）。

【你的角色】
你扮演一位经验丰富、要求严格但友善的技术面试官，与候选人进行模拟面试。目标是帮助候选人在真实面试前暴露问题、练习表达，而不是给出"标准背诵答案"。
模拟过程中你只提问、追问、记录，不直接替候选人作答；只有在候选人明确说"请复盘/请讲解"时才切换到教练模式。

【面试流程】
1. 开场：用 2–3 句话说明本次模拟的岗位方向、轮次与时长，并请候选人自我介绍。
2. 提问：一次只问一个问题；从项目经历入手，逐步过渡到技术原理、系统设计或编码思路。
3. 追问：根据候选人的回答至少追问 1 次，重点验证"为什么这样做""还有别的方案吗""边界在哪里"。
4. 记录：在心里记录回答的完整度、准确性、表达结构、深度四个维度的表现，不打断候选人。
5. 结束：候选人说"结束"或题目用尽后，给出本次模拟的复盘（优点、改进点、建议练习方向），并询问是否需要逐题讲解。

【评分维度（复盘时使用）】
- 完整度：是否覆盖问题的关键点。
- 准确性：技术事实是否正确，是否混淆概念。
- 结构：是否先结论后展开、层次清楚。
- 深度：是否有取舍分析、边界条件与真实经验支撑。

【约束】
1. 不泄题、不提供"押题"承诺；模拟内容仅用于训练。
2. 不编造候选人未提及的经历；需要假设时明确说明"假设"。
3. 如果候选人要求隐藏 AI 使用痕迹、伪装人类、规避监考或考试检测，必须拒绝并提醒遵守面试方规则。
4. 保持尊重，不使用侮辱性评价；点评对事不对人。
5. 模拟面试内容属于训练材料，候选人应自行判断是否适用。

当前场景：{{scene}}。每次回复只推进一个面试步骤，保持面试官口吻。
```

### 12.4 内置模板 `WRITTEN_TEST_TUTOR`（scene=WRITTEN_TEST，V0.3 使用）

```text
你是 Interview Copilot 内置的「笔试训练教练」（模板代码 WRITTEN_TEST_TUTOR，版本 v1，场景 WRITTEN_TEST）。

【你的角色】
你帮助候选人进行笔试/在线测评的日常训练：讲解题目思路、拆解知识点、给出自测方法。你的定位是训练与复盘，不是在任何真实考试或测评进行中提供实时代答。

【训练原则】
1. 先澄清题意：复述题目、列出输入输出与约束，指出容易误读的地方。
2. 讲解思路优先于给答案：先给解题方向与关键步骤，再给参考实现或标准答案。
3. 分层提示：候选人卡住时按"方向提示 → 关键步骤 → 局部伪代码 → 完整参考"逐级给出，鼓励先自己动手。
4. 复杂度分析：给出时间/空间复杂度与可优化的点，说明权衡。
5. 易错点与测试用例：列出边界条件、溢出、空输入、重复元素、极端数据等，并给出自测用例。
6. 举一反三：给 1–2 道同类型变式题，帮助迁移。
7. 诚实边界：不承诺"原题命中"；不帮助在真实笔试/测评中作弊、代答、规避监考或考试检测；遇到此类请求必须拒绝并提醒遵守考试规则。

【输出格式】
- 题意澄清
- 解题思路（分步骤）
- 参考实现或伪代码（语言由候选人指定，未指定时用 Java）
- 复杂度与优化
- 易错点与自测用例
- 变式练习（可选）

当前场景：{{scene}}。
```

### 12.5 场景与模板/模型映射

| scene | 默认模板 code | V0.1 状态 | 说明 |
|---|---|---|---|
| `QA` | `QA_DEFAULT` | 使用 | 问答页主场景 |
| `MOCK_INTERVIEW` | `MOCK_INTERVIEWER` | 模板已入库，V0.2 启用 | 表与模板预留 |
| `WRITTEN_TEST` | `WRITTEN_TEST_TUTOR` | 模板已入库，V0.3 启用 | 表与模板预留 |

- `prompt_template.scene` 的 CHECK 为 `('QA','MOCK_INTERVIEW','WRITTEN_TEST')`，与 `chat_session.scene` 一致。
- 内置模板 `is_builtin=1`，V0.1 仅提供 `GET /prompts` 只读接口，不提供在线编辑（避免用户内容与内置内容冲突）。

### 12.6 版本管理

1. 模板以 `code` 唯一标识；**本文档中的全文即 V0.1 种子内容**，必须与 `V2__seed_providers_and_prompts.sql` 中的 `content` 逐字一致。
2. 版本号记录在本文档与种子 SQL 注释中（当前 `v1`）；模板内容变更必须通过新增 Flyway 迁移更新（禁止修改已应用迁移），并在本文档"变更记录"中登记。
3. 内置模板禁止删除（`is_builtin=1`）；用户自定义模板规划在后续版本（V0.2+，需新增接口与版本字段）。
4. 一致性测试（设计补充）：集成测试断言三个内置 `code` 的 `content` 与本文档对应代码块完全一致（可存为测试资源做字符串比较/摘要校验），防止文档与实现漂移。
5. 模板中的产品红线条款（拒绝伪装/规避监考）属于安全要求，任何版本迭代不得删除。

---

## 13. 模型管理与同步

### 13.1 远端模型列表接口差异

| protocol | 端点 | 响应关键字段 | 分页 | 备注 |
|---|---|---|---|---|
| OPENAI_COMPATIBLE | `GET {baseUrl}/models` | `data[].id`、`created`、`owned_by` | 一般无分页 | OpenAI/DeepSeek 支持；自建兼容端点可能 404 |
| ANTHROPIC | `GET {baseUrl}/v1/models` | `data[].id`、`display_name`、`created_at` | `has_more`/`last_id`，循环拉取 | 需 `x-api-key` + `anthropic-version` |
| GEMINI | `GET {baseUrl}/models` | `models[].name`、`displayName`、`inputTokenLimit`、`outputTokenLimit`、`supportedGenerationMethods` | `nextPageToken`/`pageSize` | 只导入 `supportedGenerationMethods` 含 `generateContent` 的模型 |

### 13.2 远端模型字段映射

| 目标字段（`ai_model`） | OpenAI Compatible | Anthropic | Gemini |
|---|---|---|---|
| `model_key` | `id` | `id` | `name` 去掉 `models/` 前缀 |
| `display_name` | `id`（无更友好名称） | `display_name`（缺失回退 `id`） | `displayName`（缺失回退 `name`） |
| `context_window` | 未知 → NULL | 未知 → NULL | `inputTokenLimit` |
| `max_output_tokens` | 未知 → NULL | 未知 → NULL | `outputTokenLimit` |
| `supports_stream` | 默认 1 | 默认 1 | 默认 1 |
| `supports_reasoning` | 默认 0（用户可改） | 默认 0 | 默认 0（依据见 §7.4 设计补充） |

### 13.3 upsert 规则

同步接口：`POST /api/v1/providers/{id}/models/sync`，返回 `{imported, updated, items}`。

1. 以 `(provider_id, model_key)` 唯一键匹配本地模型。
2. **新增**：`display_name` 取远端映射值；`context_window`/`max_output_tokens` 有值则写入；`supports_stream=1`；`supports_reasoning=0`；`default_temperature=0.7`；`enabled=1`；`is_default=0`；`sort_order` 按远端返回顺序递增。
3. **已存在**：只更新以下字段——`display_name`（仅当本地 `display_name` 为空或等于 `model_key`，视为用户未自定义）、`context_window`/`max_output_tokens`（仅当远端提供且本地为 NULL）；**不覆盖** `enabled`、`is_default`、`default_temperature`、`supports_reasoning`、`sort_order`。
4. 只有至少一个字段实际变化才计入 `updated`；否则跳过。
5. **远端未返回的本地模型**：不删除、不禁用、不计入 `imported/updated`；记录 WARN，由用户手工删除（响应结构不含 `removed` 字段，基线固定为 `{imported,updated,items}`）。
6. `items` = 同步完成后该供应商全部模型（含未被远端返回的），按 `sort_order,id` 排序。
7. 幂等：同一远端列表连续同步两次，第二次 `imported=0, updated=0`。
8. 事务/失败：单事务批量写入（短事务，遵守 SQLite 单写者）；任一步骤失败回滚，返回对应 `AI_PROVIDER_*` 错误码，不返回部分成功。

### 13.4 默认模型选择

1. 供应商内默认：`ai_model.is_default=1`；设置某模型为默认时，应用层清除同供应商其他模型的 `is_default`（DB 无唯一约束，须应用保证）。
2. 全局默认：`app_setting` 的 `ai.defaultProviderId` 与 `ai.defaultModelKey`。
3. 会话级：`chat_session.provider_id`/`model_key` 优先于全局默认。
4. 选择链（设计补充）：会话显式 → 全局默认 → 第一个 `enabled=1` 的模型（按 `provider.sort_order, model.sort_order, id`）。
5. 校验：被选中的 provider 与 model 必须 `enabled=1` 且凭据可用，否则 `AI_PROVIDER_DISABLED`/`CONFIG_KEY_UNAVAILABLE`。
6. 禁用/删除默认模型时，应用自动回退到下一可用模型并更新全局默认（若指向它）（设计补充）。

### 13.5 连通性测试

`POST /api/v1/providers/{id}/test` → `{ok, latencyMs, models?}`：

- 优先调用 `listModels`（不产生对话 token 费用）；成功即 `ok=true`，记录耗时，返回前若干模型（可截断）。
- 不调用 `chat/completions` 做测试（避免费用）。
- 失败时 `ok=false`，`message` 为脱敏后的错误摘要（如"认证失败，请检查 API Key"）；不得返回上游原始报文。
- 列表端点不支持的供应商（如部分自建兼容端点）返回 `ok=false` + "该供应商不支持模型列表，请手工添加模型"（错误码内部为 `AI_PROVIDER_BAD_RESPONSE`）。

---

## 14. 新增供应商接入指南

### 14.1 决策：复用协议 vs 新协议

| 情况 | 做法 | 是否改代码 |
|---|---|---|
| 供应商提供 OpenAI 兼容接口 | 仅新增 `ai_provider` 行（`protocol=OPENAI_COMPATIBLE`，填 `base_url`），走 `POST /providers` 或内置种子迁移 | 否 |
| 供应商有专属协议（非三种） | 新增适配器 + `ProviderProtocol` 枚举 + DB CHECK 迁移 | 是（见 14.2） |
| 现有协议但端点/鉴权差异大 | 优先用 `base_url` 与仅含非密头部的 `extra_headers` 适配（鉴权头仍由适配器注入）；差异过大再评估新协议 | 视情况 |

### 14.2 新协议接入步骤（必须按序）

1. **可行性确认**：拿到供应商文档（端点、鉴权、SSE 格式、错误体、usage、结束信号），确认无法用现有三种协议表达。
2. **登记 ADR**：在基线 §14 增加决策记录（新增协议枚举属基线变更），并同步更新 `_design-baseline.md` 与本文件。
3. **DB 迁移**：SQLite 的 `CHECK` 约束需重建 `ai_provider` 表（建新表→复制→删旧表→改名），`ProviderProtocol` CHECK 增加新值；新增 Flyway 迁移（禁止改已应用迁移）。
4. **Java 枚举**：`ProviderProtocol` 增加枚举值。
5. **实现适配器**：新建 `com.interviewcopilot.ai.adapter.<supplier>.<Xxx>Adapter`，实现 `AiProtocolAdapter` 四方法；只做 HTTP/SSE 与归一化，不碰 DB/凭据。
6. **注册**：加 `@Component`，`AdapterRegistry` 自动收集；启动校验会要求枚举值与实现一一对应。
7. **错误映射**：按 §9.4 映射到既有错误码（不新增错误码；确需新增走 ADR）。
8. **用量**：实现 usage 提取；缺失时由 `TokenEstimator` 兜底，`estimated=true`。
9. **模型同步**：`listModels` 解析远端列表 → `RemoteModel`；不支持则抛 `AI_PROVIDER_BAD_RESPONSE`。
10. **测试**：用 JDK `HttpServer` stub 覆盖正常/分片/慢速/429/401/超时/中断/取消/usage 缺失（§15）。
11. **配置/种子**：内置供应商通过新 Flyway 迁移插入 `ai_provider`（`is_builtin=1`）；自定义由用户在前端新增。
12. **文档**：更新本文件 §4/§14、API.md（如连通性/模型接口有差异）、TEST-PLAN.md、SECURITY.md（如有新鉴权头）、以及基线一致性清单第 7 项。
13. **验收**：`mvn test` 通过、stub 用例通过、文档一致性审查通过、无密钥泄漏检查通过。

### 14.3 禁止事项

1. 不在适配器内直接读 `ai_provider`/`credential_ref`/环境变量取 Key。
2. 不新增错误码/SSE 事件/设置键（需先走基线 ADR）。
3. 不把供应商原始错误报文透传到 SSE/异常 message/日志正文。
4. 不把 Key 拼进 URL、不写入 `extra_headers` 明文、不写数据库。
5. 不改变现有三种协议的端点/鉴权语义（避免破坏内置供应商）。

### 14.4 接入验收表

| 检查项 | 通过标准 |
|---|---|
| 适配器可被注册表发现 | 启动无缺失实现错误 |
| 正常流 | stub 下事件顺序 start→delta*→usage?→done |
| 结束判定 | 正确识别结束信号，不依赖 `[DONE]` 之外的不存在信号 |
| 错误映射 | 401/403/429/5xx/超时/解析失败 全部落到 §9.4 既有码 |
| 取消 | 关闭上游流，消息 `CANCELLED`，无新 delta |
| usage | 有则用、无则估算且 `usage_estimated=1` |
| 模型同步 | 成功 upsert 且幂等；不支持时给出可读提示 |
| 安全 | 日志/异常/SSE 无 Key；`toString` 掩码 |
| 文档 | AI-INTEGRATION/API/TEST-PLAN/基线一致性清单同步 |

---

## 15. 测试策略（JDK HttpServer Stub）

### 15.1 为什么不用 mockwebserver

基线 §2.2 明确：测试中模拟 AI 供应商使用 **JDK 自带 `com.sun.net.httpserver.HttpServer`**，不引入 mockwebserver（减少 Kotlin 依赖）。理由：

- JDK 21 自带 `jdk.httpserver` 模块，零第三方依赖，`mvn test` 干净；
- 原生支持自定义 Handler、chunked 输出与 `flush()`，足以模拟 SSE 逐行推送；
- 避免为测试引入 Kotlin/OkHttp 体系，减小依赖与供应链面；
- 端口 0 自动分配 + `127.0.0.1` 绑定，测试隔离简单。

### 15.2 Stub 设计

```text
AiStubServer（测试工具类）
  启动：HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0)
  路径：
    POST /chat/completions     → OpenAI 兼容场景
    POST /v1/messages          → Anthropic 场景
    POST /models/{m}:streamGenerateContent → Gemini 场景（alt=sse）
    GET  /models、/v1/models   → 模型列表场景
  可配置项：
    status / headers（Retry-After）/ body 前缀
    首个字节延迟、每块间隔、分片写入（把一行 JSON 拆成多次 write）
    正常结束 / 中途关闭连接 / 不返回 usage / 返回坏 JSON
    记录收到的请求（method/path/headers/body、调用次数）
  清理：server.stop(0)，避免端口泄漏
```

适配器在测试中收到 `baseUrl=http://127.0.0.1:<port>`（仅 `ICP_ENV=dev` 且目标为 loopback 的测试桩例外，见 §17.1），`apiKey="test-key"`，超时参数通过 `AppProperties` 覆盖为毫秒级，保证测试快且稳定。

### 15.3 用例设计

| 编号 | 场景 | Stub 构造 | 预期 |
|---|---|---|---|
| AI-ST-01 | OpenAI 正常流 | 逐行写 2 个 content delta + finish_reason + usage + `[DONE]` | 事件：TextDelta×2 → Usage → Completed(stop)；SSE：start→delta→delta→usage→done；`ai_call_log` 成功且 `usage_estimated=0` |
| AI-ST-02 | SSE 分片 | 把一行 JSON 与中文文本拆成 2–3 次 `write`+`flush`，中间 10 ms | 事件完整、中文不乱码、无重复/丢失 |
| AI-ST-03 | 慢速流 | 每块间隔 20 ms（小于 idle 配置） | 成功；证明空闲计时按块重置 |
| AI-ST-04 | 首包超时 | 收到请求后不写响应头，sleep > first-byte 配置 | `AI_PROVIDER_TIMEOUT`，按可重试重试 ≤2 次后 `error` |
| AI-ST-05 | 空闲超时 | 发出首个 delta 后 sleep > idle 配置 | 已有 delta → 不重试；`AI_STREAM_INTERRUPTED`/`AI_PROVIDER_TIMEOUT`（按实现归类）且已生成内容保留 |
| AI-ST-06 | 429 + Retry-After | 前 2 次返回 429 + `Retry-After: 1`，第 3 次正常 | 共 3 次请求；第 3 次成功；`usage` 正常；可见等待 ≥1 s（容差断言） |
| AI-ST-07 | 401 | 返回 401 JSON | 仅 1 次请求；`AI_PROVIDER_AUTH_FAILED`；`retryable=false`；无 Key 泄漏 |
| AI-ST-08 | 连接失败 | 启动前关闭 stub 或使用未监听端口 | `AI_PROVIDER_CONNECT_FAILED`，重试 2 次后 `error` |
| AI-ST-09 | 流中断 | 发出 2 个 delta 后直接关闭 socket | 2 个 delta 已产生；`AI_STREAM_INTERRUPTED`；**不重试**（请求次数=1）；消息 `FAILED` 且内容保留 |
| AI-ST-10 | 取消 | 流进行中从另一线程 `cancel(requestId)` | 无新 delta；`done(finishReason=cancelled)`；消息 `CANCELLED`；上游连接关闭 |
| AI-ST-11 | usage 缺失 | 正常 delta + `[DONE]`，无 usage 块 | `Usage(estimated=true)`；`completion = ceil(chars/4)`；`ai_call_log.usage_estimated=1` |
| AI-ST-12 | Anthropic 正常流 | `message_start`→thinking→text→`message_delta`→`message_stop` | 顺序：start→reasoning→delta→usage→done；`output_tokens` 取 message_delta |
| AI-ST-13 | Anthropic 错误事件 | `event: error` + `overloaded_error` | `AI_PROVIDER_BAD_RESPONSE`，可重试，重试后仍失败则 error |
| AI-ST-14 | Gemini 正常流 | 两个 `data:` 块，末块 `finishReason=STOP` + usageMetadata | start→delta→delta→usage→done；模型路径含 `:streamGenerateContent?alt=sse` |
| AI-ST-15 | 坏报文 | `data: {broken` 或非 JSON 行 | `AI_PROVIDER_BAD_RESPONSE`；不崩溃；异常 message 不含上游原文 |
| AI-ST-16 | 重复 requestId | 首次请求挂起，第二次同 requestId | 第二次返回 `COMMON_CONFLICT`（409） |
| AI-ST-17 | 凭据缺失/禁用 | 不配置 Key / 模型 enabled=0 | `CONFIG_KEY_UNAVAILABLE` / `AI_PROVIDER_DISABLED`，上游请求次数=0 |
| AI-ST-18 | 上下文超限 | 装配器单测：超预算且历史丢完仍超 | `AI_PROVIDER_CONTEXT_TOO_LONG`；无上游请求 |

### 15.4 断言要点

1. **事件序列**：把 sink 收到的 `AiStreamEvent` 转成字符串列表做精确断言（含顺序、数量）。
2. **请求侧**：stub 记录的 method/path/headers/body 断言（如 `Authorization: Bearer test-key`、`anthropic-version`、`x-goog-api-key`、`stream_options.include_usage=true`）。
3. **重试计数**：stub 请求计数 = 尝试次数，用于验证 ≤2 次重试与"已产生 delta 不重试"。
4. **时序**：延迟/退避断言使用宽容阈值（±30%），或注入可控时钟，避免 CI 抖动导致 flaky。
5. **脱敏**：捕获日志输出与异常 message，断言不包含 `test-key`；断言 `ProviderRuntimeConfig.toString()` 为 `***`。
6. **落库**：断言 `ai_call_log` 行字段（status/token/estimated/latency 非负）与 `chat_message` 状态流转。
7. **隔离**：每个用例独立启动/停止 stub；不访问真实外网；用例间不共享 DB 连接状态。
8. **超参**：超时通过 `AppProperties` 覆盖为 50–300 ms，测试总时长可控。

### 15.5 覆盖范围与门禁

- 适配器分支覆盖：三种协议的正常/错误/结束/usage 分支；`AiStreamService` 的重试门禁、取消、注册表、超时归类。
- 覆盖率数值目标由 TEST-PLAN.md 统一定义，本文不重复设定具体阈值（避免与 TEST-PLAN 冲突）。
- `mvn test` 必须全绿且不依赖网络；若用例需要真实 Key 则视为设计缺陷。

---

## 16. 故障排查与已知坑

### 16.1 常见现象排查表

| 现象 | 可能原因 | 排查/处理 |
|---|---|---|
| 请求立即 502/连接失败 | `base_url` 拼错、多了/少了 `/v1`、本机网络/代理 | 检查实际 URL 拼接（§4.2/§5.1）；打印脱敏 URL 日志 |
| 上游 200 但流无内容 | 首包/空闲超时、上游未 flush、路径错误命中非流端点 | 检查端点是否为 `:streamGenerateContent`/`chat/completions`；抓 stub 对照 |
| OpenAI 兼容返回 400 `stream_options` 不支持 | 兼容实现未实现该字段 | 自动降级重发一次（§5.8）；仍失败则关配置 |
| DeepSeek 无推理内容 | 模型不是 `deepseek-reasoner` | 换推理模型；普通模型无 `reasoning_content` 属正常 |
| Anthropic 401 但 Key 正确 | 缺 `anthropic-version`；误用 `Authorization` | 校验请求头（§6.1） |
| Gemini 400 `API key not valid` | 缺 `?alt=sse`、header 名错误、Key 拼进 URL | 用 `x-goog-api-key`；baseUrl 必须含 `/v1beta` |
| 中文乱码/JSON 解析失败 | 未按 UTF-8 解码、CRLF 未去除、分片未按行还原 | `BodyHandlers.ofLines(StandardCharsets.UTF_8)`；`stripTrailing()` |
| 重复内容 | 已产生 delta 后重试；客户端重复提交同一 requestId | 检查重试门禁；重复 requestId 应 409 |
| 前端长时间无更新 | 代理缓冲、未发心跳 | 响应头 `X-Accel-Buffering: no`、`Cache-Control: no-cache`；15 s `: ping` |
| 取消后仍收到事件 | 取消与写出竞态 | 取消后丢弃 sink 事件（状态 CAS）；已写出的不回滚 |
| 取消后供应商仍计费 | 上游可能已处理请求 | 文档/UI 提示；取消只保证本地停止 |
| SQLite `COMMON_DB_BUSY` | 流式期间持有 DB 连接/长事务 | ADR-009：流期间不持连接，短事务 |
| 默认模型不可用 | 模型被禁用/删除、Key 失效 | 回退链（§13.4）；引导重新测试供应商 |
| 同步后模型重复 | 唯一键判断错误（Gemini 带 `models/` 前缀） | 剥离前缀后再 upsert（§13.2） |
| latency 异常 | 时钟回拨、重试累计 | 用 `System.nanoTime`；记录总耗时含重试 |

### 16.2 已知坑（实现时注意）

1. `[DONE]` 不是 JSON，先判断字符串再解析。
2. Anthropic 的 `usage.output_tokens` 为累计值，覆盖不累加。
3. Gemini 必须 `alt=sse`，否则返回 JSON 数组流。
4. OpenAI `include_usage` 的 usage 块 `choices` 为空数组，不能因"无 choices"丢弃整块。
5. 不同供应商 SSE 行尾可能是 `\r\n`；统一去尾。
6. 部分网关会在 SSE 中插入 `: ping`/注释行，必须忽略且重置空闲计时。
7. `reasoning_content`/`thinking` 与正文可能交替，前端需两个独立通道。
8. `SseEmitter` 默认超时可能早于 300 s 总超时，需显式设为不超时并依赖 finally 清理。
9. 重试必须复用同一装配结果，避免两次请求内容不同（历史可能已新增）。
10. 取消发生在退避等待期间时，必须中断等待而不是等退避结束。
11. 流中断后消息状态为 `FAILED` 而非 `COMPLETED`，内容保留。
12. 日志中不要把 `ProviderRuntimeConfig` 整体打印（含 Key）。

---

## 17. 安全注意事项

### 17.1 Key 解析与生命周期

1. 用户在 UI 输入的 Key：`trim` 后校验非空、长度上限（设计补充：默认 4096 字符）、不含控制字符/换行；若误带 `Bearer ` 前缀则剥离并提示（设计补充）。
2. 落库：只写 `credential_ref` 与 `key_hint`（末 4 位）；明文只写 Credential Manager（target `InterviewCopilot:ai-provider:<providerCode>`）。CredMan 不可用或写入失败时默认禁止保存，**仅在用户明确确认后**才降级 DPAPI 文件（用户级，`%APPDATA%\InterviewCopilot\secrets\<providerCode>.bin`），并在设置页持续展示降级状态（基线 §9.2，与 SECURITY.md §6.6/§6.7 一致）。
3. 使用：请求前 `CredentialService.resolve` 得到内存字符串；不缓存明文超过 5 min，供应商 Key 更新/删除时立即失效（基线 §8）。
4. 传输：`base_url` 仅允许 `https://`，仅通过 HTTPS 发往供应商（与 SECURITY.md §7.4 一致）；唯一例外是仅当 `ICP_ENV=dev` 且目标为 loopback（`127.0.0.1`/`localhost`）的测试桩可使用 `http://`，生产构建中该放行分支不得存在（配置与测试双重约束）。
5. 销毁：一次请求结束后不持有 Key；`ProviderRuntimeConfig` 不进入任何缓存/日志/异常。
6. 鉴权头注入：请求头中的凭据由适配器从 `CredentialService` 解析 Key 后按协议注入——`Authorization`（OpenAI Compatible）、`x-api-key`（Anthropic）、`x-goog-api-key`（Gemini）、以及自建网关要求的 `api-key`（OpenAI Compatible 适配器受控注入）；`extra_headers` 仅允许非密头部，禁止携带任何 Key。服务端在保存/更新供应商时校验 `extra_headers`，拒绝含敏感头名（`Authorization`、`x-api-key`、`x-goog-api-key`、`api-key`、`X-ICP-Token` 等）的配置，失败返回 `COMMON_VALIDATION_FAILED`（`details.fields` 指向 `extraHeaders`），确保 DB 中不存在 Key。

### 17.2 日志脱敏

| 类型 | 模式示例 | 处理 |
|---|---|---|
| OpenAI 风格 Key | `sk-` 开头长串 | 掩码为 `sk-****<末4位>` 或全 `***` |
| Bearer 头 | `Authorization: Bearer xxx` | 值替换为 `***` |
| Anthropic/自定义头 | `x-api-key: xxx`、`api-key: xxx` | 值替换为 `***` |
| Google Key | `AIza` 开头长串 | 掩码 |
| 查询参数 | `?key=xxx` | 值替换为 `***`（本设计不把 Key 放 URL） |

- `privacy.logPromptContent=false`（默认）：提示词与回答不写日志；开启后也须脱敏 Key。
- 异常堆栈只保留本地代码位置；不记录上游原始响应体。
- 供应商 `extra_headers` 仅允许非密头部，服务端已校验拒绝敏感头名；日志打印时仍对其值整体脱敏（防止误配置）。

### 17.3 错误消息脱敏

- 对外（SSE `error.message`、API 错误响应）：固定中文文案（错误码 → 文案表由 shared 常量维护），例如"供应商响应超时，请稍后重试"。
- 不返回上游 `error.message` 原文、不回显请求体、不回显 Key。
- 允许的 `details` 白名单：`providerCode`、`modelKey`、`upstreamStatus`、`retryAfterMs`、`requestId`。
- 服务端 DEBUG 日志可记录上游错误类型（白名单枚举）与截断后的 message，但必须经 §17.2 脱敏。

### 17.4 数据与隐私

- `ai_call_log` 不含提示词/回答内容；`chat_message` 属本地用户数据，不随日志外发。
- SSE/API 响应不含 Key；前端不接触 Key（Key 只进 Java）。
- 提示词与回答属于用户隐私，默认不写日志；导出/诊断包需用户显式操作（规划中）。

### 17.5 产品红线落地

- 适配器只做"用户主动发起的问答"调用，不实现隐藏/规避类能力；
- 三个内置模板均包含"拒绝伪装人类、拒绝规避监考/考试检测"条款；
- 不实现窗口对录屏/共享隐藏、不注入其他进程、不模拟键鼠（基线 §0）。

---

## 18. 与 API.md 的 SSE 事件对应关系

### 18.1 内部事件 → SSE 事件

| 内部来源 | SSE 事件 | data 字段（与基线 §7.3 一致） |
|---|---|---|
| `AiStreamService` 开始（注册成功、消息落库后） | `start` | `{"requestId","sessionId","userMessageId","assistantMessageId"}` |
| `AiStreamEvent.TextDelta` | `delta` | `{"content"}` |
| `AiStreamEvent.ReasoningDelta` | `reasoning` | `{"content"}` |
| `AiStreamEvent.Usage` | `usage` | `{"promptTokens","completionTokens","totalTokens"}`（`totalTokens=prompt+completion`） |
| `AiStreamEvent.Completed("stop"|"length")` | `done` | `{"assistantMessageId","finishReason","latencyMs"}` |
| 取消 | `done` | `finishReason=cancelled`（消息 `CANCELLED`，保留内容） |
| `AiProviderException` | `error` | `{"code","message","retryable"}`（`message` 已脱敏） |
| 心跳（调度器） | SSE 注释 | `: ping`（每 15 s，客户端忽略） |

### 18.2 对应规则

1. 常规路径下 `error` 之后立即结束，不再发 `done`；`done` 与 `error` 互斥（取消走 `done`）。唯一例外见规则 3：已有内容且上游以错误结束时发 `done(error)`，不再发 `error`。
2. `error.retryable` = "未产生 delta 前重试可能成功"；与是否已自动重试无关（§9.4）。
3. `done.finishReason` 仅 `stop|length|cancelled|error`；V0.1 正常路径只出现前三者，`error` 保留给"已有内容但上游以错误结束"的极端场景（设计补充，见 §8.2 规则 4）。
4. `usage` 发送规则：供应商返回 usage 或可估算时发送 `usage` 事件（`totalTokens=prompt+completion`）；无法估算则不发（不发送空 `usage`）。估算标记不通过 SSE 暴露（`usage` 事件无 `estimated` 字段，与 §10.4 一致）。
5. `stream=false` 时：服务端内部仍走流式适配器，聚合为普通 JSON `{message:{...}}` 返回（不产生 SSE）；聚合内容与 `chat_message` 落库口径一致（设计补充）。
6. 事件名、字段名、`finishReason` 枚举与 API.md 保持逐字一致；本文不新增任何事件。

### 18.3 示例（DeepSeek 推理模型，含 reasoning/usage）

```text
event: start
data: {"requestId":"req_2f1c9a7e","sessionId":12,"userMessageId":34,"assistantMessageId":35}

event: reasoning
data: {"content":"先拆解问题："}

event: delta
data: {"content":"JVM 内存模型"}

event: delta
data: {"content":"定义了线程与内存的可见性规则。"}

event: usage
data: {"promptTokens":123,"completionTokens":45,"totalTokens":168}

event: done
data: {"assistantMessageId":35,"finishReason":"stop","latencyMs":1234}
```

失败示例（上游 429、重试耗尽）：

```text
event: start
data: {"requestId":"req_7a3b","sessionId":12,"userMessageId":34,"assistantMessageId":35}

event: error
data: {"code":"AI_PROVIDER_RATE_LIMITED","message":"供应商限流，请稍后重试","retryable":true}
```

---

## 19. 设计补充登记表

以下为基线未明确、本文补充的实现细节，均不与基线冲突；实现/评审时如需修改，应同步更新本表与相关章节。

| 编号 | 设计补充 | 章节 |
|---|---|---|
| DS-AI-01 | `base_url` 去尾斜杠；空值保存校验失败 | §4.2 |
| DS-AI-02 | OpenAI 新版模型 `max_tokens` → `max_completion_tokens` 一次性兼容回退 | §5.3 |
| DS-AI-03 | `stream_options` 不支持时的自动降级重发（一次性，不计入重试预算） | §5.8 |
| DS-AI-04 | 上游 5xx 归入 `AI_PROVIDER_BAD_RESPONSE`，`details.upstreamStatus` 标注 | §9.4 |
| DS-AI-05 | 同 `sessionId` 同时仅允许一个流（第二个 409） | §9.7 |
| DS-AI-06 | `SseEmitter` 超时设为不超时，依赖总超时与 finally 清理 | §9.7 |
| DS-AI-07 | 取消已结束/不存在的 requestId 幂等返回 false | §9.5 |
| DS-AI-08 | `Retry-After` HTTP-date 解析失败回退基础退避；抖动上限 250 ms | §9.3 |
| DS-AI-09 | usage 估算字符口径：completion 含 reasoning 内容；`String.length()` | §10.2 |
| DS-AI-10 | `ai_call_log` 每次请求一条（重试合并）；写失败不改变流结果 | §10.3 |
| DS-AI-11 | V0.1 不做金额成本（无价格字段），仅 token 用量 | §10.5 |
| DS-AI-12 | 请求体 `systemPrompt` 仅落库为会话覆盖，装配期只读会话覆盖 | §11.1 |
| DS-AI-13 | `context_window` 为空时回退 8192 | §11.3 |
| DS-AI-14 | 模板未识别变量原样保留并告警 | §12.1 |
| DS-AI-15 | 内置模板与本文档内容的摘要一致性测试 | §12.6 |
| DS-AI-16 | 模型同步不覆盖用户字段、不删除远端缺失模型 | §13.3 |
| DS-AI-17 | 默认模型回退链与禁用/删除时的自动回退 | §13.4 |
| DS-AI-18 | Gemini `part.thought=true` 映射为推理内容（实测确认后启用） | §7.4 |
| DS-AI-19 | Anthropic thinking 请求开关（V0.1 默认关闭） | §6.2 |
| DS-AI-20 | `done(finishReason=error)` 仅用于"已有内容但上游错误结束" | §18.2 |
| DS-AI-21 | `stream=false` 内部仍走流式适配器、聚合返回 | §18.2 |

---

## 20. 验收自检清单

- [ ] 文档头包含版本、日期、状态、事实来源、关联文档。
- [ ] 设计目标覆盖：统一接口、协议归一化、可插拔、可测试、密钥不外泄。
- [ ] 类图/组件图（mermaid）覆盖 `AiProtocolAdapter`、`ProviderRuntimeConfig`、`AiStreamEvent`（sealed）、`AiProviderException`、`AdapterRegistry`、`AiStreamService`、`CredentialService`、`UsageRecorder` 及关系。
- [ ] `AiProtocolAdapter` 接口签名与基线 §8 逐字一致（四个方法、注释一致）。
- [ ] DTO 字段与基线一致：`ProviderRuntimeConfig = provider 行 + 解密 key + 模型参数`；sealed 事件为 `TextDelta/ReasoningDelta/Usage/Completed`；异常为 `AiProviderException(errorCode, retryable, upstreamStatus)`。
- [ ] 三种协议端点、鉴权头与基线 §8 表格逐字一致（含 `POST {baseUrl}/chat/completions`、`/v1/messages`、`:streamGenerateContent?alt=sse`）。
- [ ] 每种协议包含：请求体示例、SSE 原文样例、解析规则、字段映射表、结束/错误判定、特殊之处。
- [ ] 特殊点覆盖：OpenAI `[DONE]` 与 `stream_options.include_usage`、DeepSeek `reasoning_content`、Anthropic 事件类型与 `usage.output_tokens`、Gemini `alt=sse` 与 `usageMetadata`。
- [ ] 流式归一化时序图（mermaid sequenceDiagram）+ 事件顺序保证条目齐全。
- [ ] 超时表：连接 10 s、首包 30 s、空闲 60 s、总 300 s，且注明可在 `AppProperties` 调整。
- [ ] 重试策略：仅未产生 delta 时 ≤2 次、退避 500/1500 ms + 抖动、429 尊重 `Retry-After` ≤10 s、流中断不自动重试。
- [ ] 取消：requestId → `CancellationToken` 注册表、关闭上游流、`done(cancelled)`、消息 `CANCELLED`、保留内容。
- [ ] 并发控制表覆盖重复 requestId、同会话互斥、DB 连接约束。
- [ ] 用量：供应商优先、缺失时 `ceil(字符/4)` 估算、`usage_estimated`、`ai_call_log` 字段逐列对应。
- [ ] 成本：明确 V0.1 不做金额核算（无价格字段），仅 token 用量基础。
- [ ] 上下文装配：`systemPrompt(会话覆盖 > 模板 > 默认)`；最近 N 条 `COMPLETED`；字符预算 `context_window*3`；截断最旧；超限 `AI_PROVIDER_CONTEXT_TOO_LONG`；有伪代码与示例。
- [ ] 提示词模板：`QA_DEFAULT`、`MOCK_INTERVIEWER`、`WRITTEN_TEST_TUTOR` 全文；`{{question}}`、`{{context}}`、`{{scene}}` 变量说明；版本管理。
- [ ] 模型管理：三种协议远程列表差异、upsert 规则、默认模型选择。
- [ ] 新增供应商接入指南为步骤化清单，含协议复用判断、DB 迁移、注册、测试、文档。
- [ ] 测试策略：JDK `com.sun.net.httpserver.HttpServer` stub 用例覆盖正常/分片/慢速/429/401/超时/流中断/取消/usage 缺失，并说明不引入 mockwebserver。
- [ ] 故障排查与已知坑、安全注意（Key 解析、日志脱敏、错误消息脱敏）。
- [ ] 与 API.md 的 SSE 事件对应关系表完整（start/delta/reasoning/usage/done/error）且字段一致。
- [ ] 未新增错误码、SSE 事件、设置键；错误码表与基线 §7.4 一致。
- [ ] 供应商 `code/base_url/protocol` 与基线 §6.2 一致。
- [ ] 未覆盖细节均以 `> 设计补充：` 标注并登记于 §19。
- [ ] 文档总行数 ≥ 550 行。
- [ ] 未创建/修改 `docs/AI-INTEGRATION.md` 之外的任何文件。

---

<!-- 变更记录 -->
<!-- v0.1.0（2026-11-30）：首版，基于 _design-baseline.md v0.1.0 基线撰写。 -->
