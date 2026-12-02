package com.interviewcopilot.ai.adapter.anthropic;

import java.util.function.Consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * Anthropic Messages API 的事件解析器（TASK-021）。
 *
 * <p>Anthropic 的 SSE 使用 `event: <type>` + `data: {...}` 两行一组。本解析器
 * 维护"最近一次 event 类型"并在收到 data 行时据此分派：
 * <table>
 *   <tr><th>event</th><th>产生的事件</th></tr>
 *   <tr><td>message_start</td><td>记录 {@code message.usage.input_tokens}（暂存，不立即上报）</td></tr>
 *   <tr><td>content_block_delta（text_delta）</td><td>TextDelta</td></tr>
 *   <tr><td>content_block_delta（thinking_delta）</td><td>ReasoningDelta</td></tr>
 *   <tr><td>message_delta</td><td>记录 {@code usage.output_tokens}；合并后**只上报一次** Usage</td></tr>
 *   <tr><td>message_stop</td><td>Completed</td></tr>
 *   <tr><td>error</td><td>按 {@code error.type} 映射错误码</td></tr>
 * </table>
 *
 * <p>Usage 合并规则（验收要求）：{@code message_start} 给出 input_tokens，
 * {@code message_delta} 给出 output_tokens；两者在同一事件里**一次性**上报，
 * 避免前端看到两条不完整的 usage。
 */
public class AnthropicEventParser {

    private final ObjectMapper objectMapper;
    private String pendingEvent;
    private int inputTokens;
    private int outputTokens;
    private boolean hasInput;
    private boolean hasOutput;
    private boolean usageEmitted;
    private boolean completed;

    public AnthropicEventParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean isDone() {
        return completed;
    }

    /** 喂入一行原始 SSE 文本。 */
    public void feed(String rawLine, Consumer<AiStreamEvent> sink) {
        if (rawLine == null || completed) {
            return;
        }
        String line = rawLine.trim();
        if (line.isEmpty() || line.startsWith(":")) {
            return;
        }
        if (line.startsWith("event:")) {
            pendingEvent = line.substring("event:".length()).trim();
            return;
        }
        if (!line.startsWith("data:")) {
            return;
        }
        String payload = line.substring("data:".length()).trim();
        if (payload.isEmpty() || "[DONE]".equals(payload)) {
            // Anthropic 不使用 [DONE]，但容错处理为结束
            if ("[DONE]".equals(payload)) {
                finish(sink);
            }
            return;
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (Exception parseError) {
            return; // 单行容错
        }
        String type = root.path("type").asText(pendingEvent == null ? "" : pendingEvent);
        switch (type) {
            case "message_start" -> handleMessageStart(root);
            case "content_block_delta" -> handleContentBlockDelta(root, sink);
            case "message_delta" -> handleMessageDelta(root, sink);
            case "message_stop" -> finish(sink);
            case "error" -> throw mapError(root);
            case "ping" -> {
                // 心跳，忽略
            }
            default -> {
                // 未知事件类型：忽略（前向兼容）
            }
        }
        // 消费掉当前 event 标记，避免污染下一条 data
        if (pendingEvent != null) {
            pendingEvent = null;
        }
    }

    private void handleMessageStart(JsonNode root) {
        JsonNode usage = root.path("message").path("usage");
        if (usage.isObject()) {
            inputTokens = usage.path("input_tokens").asInt(0);
            hasInput = usage.has("input_tokens");
        }
    }

    private void handleContentBlockDelta(JsonNode root, Consumer<AiStreamEvent> sink) {
        JsonNode delta = root.path("delta");
        String deltaType = delta.path("type").asText("");
        if ("text_delta".equals(deltaType)) {
            String text = delta.path("text").asText("");
            if (!text.isEmpty()) {
                sink.accept(new AiStreamEvent.TextDelta(text));
            }
        } else if ("thinking_delta".equals(deltaType)) {
            String thinking = delta.path("thinking").asText("");
            if (!thinking.isEmpty()) {
                sink.accept(new AiStreamEvent.ReasoningDelta(thinking));
            }
        }
    }

    private void handleMessageDelta(JsonNode root, Consumer<AiStreamEvent> sink) {
        JsonNode usage = root.path("usage");
        if (usage.isObject() && usage.has("output_tokens")) {
            outputTokens = usage.path("output_tokens").asInt(0);
            hasOutput = true;
        }
        // message_delta 是 usage 的最终来源：此时一次性上报合并结果
        emitUsage(sink);
    }

    /**
     * 合并上报 usage：只有见到 output_tokens 或流结束时才发，且**只发一次**。
     */
    private void emitUsage(Consumer<AiStreamEvent> sink) {
        if (usageEmitted) {
            return;
        }
        if (!hasInput && !hasOutput) {
            return;
        }
        usageEmitted = true;
        sink.accept(new AiStreamEvent.Usage(inputTokens, outputTokens, false));
    }

    private void finish(Consumer<AiStreamEvent> sink) {
        if (completed) {
            return;
        }
        emitUsage(sink);
        completed = true;
        sink.accept(new AiStreamEvent.Completed(AiStreamEvent.Completed.STOP));
    }

    /** 流自然结束（未收到 message_stop）时调用。 */
    public void finishIfNeeded(Consumer<AiStreamEvent> sink) {
        finish(sink);
    }

    private static AiProviderException mapError(JsonNode root) {
        String errorType = root.path("error").path("type").asText("");
        ErrorCode code;
        boolean retryable;
        switch (errorType) {
            case "authentication_error", "permission_error" -> {
                code = ErrorCode.AI_PROVIDER_AUTH_FAILED;
                retryable = false;
            }
            case "rate_limit_error", "overloaded_error" -> {
                code = ErrorCode.AI_PROVIDER_RATE_LIMITED;
                retryable = true;
            }
            case "invalid_request_error" -> {
                code = ErrorCode.AI_PROVIDER_BAD_RESPONSE;
                retryable = false;
            }
            case "api_error" -> {
                code = ErrorCode.AI_PROVIDER_CONNECT_FAILED;
                retryable = true;
            }
            default -> {
                code = ErrorCode.AI_PROVIDER_BAD_RESPONSE;
                retryable = false;
            }
        }
        return new AiProviderException(code, retryable, null, null);
    }

    /** 供测试断言：已记录的 input tokens。 */
    public int inputTokens() {
        return inputTokens;
    }

    /** 供测试断言：已记录的 output tokens。 */
    public int outputTokens() {
        return outputTokens;
    }
}
