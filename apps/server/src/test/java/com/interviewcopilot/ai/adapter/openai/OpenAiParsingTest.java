package com.interviewcopilot.ai.adapter.openai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-OPENAI-001/002：SSE 行解析容错、请求体/请求头组装、错误码映射。
 */
class OpenAiParsingTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private static ProviderRuntimeConfig config(Map<String, String> headers) {
        return new ProviderRuntimeConfig(
                2L, "deepseek", ProviderProtocol.OPENAI_COMPATIBLE,
                "https://api.deepseek.com/v1", "sk-test-key-1234", "deepseek-chat",
                headers, 0.7, 1024);
    }

    // ---- UT-OPENAI-001 ----

    @Test
    void parsesContentDeltasUntilDone() {
        OpenAiSseParser parser = new OpenAiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed("data: {\"choices\":[{\"delta\":{\"content\":\"JVM\"}}]}", events::add);
        parser.feed("", events::add);
        parser.feed(": keep-alive", events::add);
        parser.feed("data: {\"choices\":[{\"delta\":{\"content\":\"内存\"}}]}", events::add);
        parser.feed("data: [DONE]", events::add);

        assertThat(events).hasSize(3);
        assertThat(((AiStreamEvent.TextDelta) events.get(0)).content()).isEqualTo("JVM");
        assertThat(((AiStreamEvent.TextDelta) events.get(1)).content()).isEqualTo("内存");
        assertThat(events.get(2)).isInstanceOf(AiStreamEvent.Completed.class);
        assertThat(((AiStreamEvent.Completed) events.get(2)).finishReason()).isEqualTo("stop");
        assertThat(parser.isDone()).isTrue();
    }

    @Test
    void separatesReasoningFromContent() {
        OpenAiSseParser parser = new OpenAiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"先分析问题\"}}]}", events::add);
        parser.feed("data: {\"choices\":[{\"delta\":{\"content\":\"答案\"}}]}", events::add);

        assertThat(events.get(0)).isInstanceOf(AiStreamEvent.ReasoningDelta.class);
        assertThat(((AiStreamEvent.ReasoningDelta) events.get(0)).content()).isEqualTo("先分析问题");
        assertThat(events.get(1)).isInstanceOf(AiStreamEvent.TextDelta.class);
        assertThat(((AiStreamEvent.TextDelta) events.get(1)).content()).isEqualTo("答案");
    }

    @Test
    void emitsUsageWithEstimatedFalse() {
        OpenAiSseParser parser = new OpenAiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed("data: {\"usage\":{\"prompt_tokens\":12,\"completion_tokens\":7},\"choices\":[]}", events::add);

        assertThat(events).hasSize(1);
        AiStreamEvent.Usage usage = (AiStreamEvent.Usage) events.get(0);
        assertThat(usage.promptTokens()).isEqualTo(12);
        assertThat(usage.completionTokens()).isEqualTo(7);
        assertThat(usage.estimated()).isFalse();
    }

    @Test
    void respectsFinishReasonLength() {
        OpenAiSseParser parser = new OpenAiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed("data: {\"choices\":[{\"delta\":{\"content\":\"x\"},\"finish_reason\":\"length\"}]}", events::add);
        parser.feed("data: [DONE]", events::add);

        assertThat(((AiStreamEvent.Completed) events.get(events.size() - 1)).finishReason())
                .isEqualTo("length");
    }

    @Test
    void handlesMissingDoneByFinish() {
        OpenAiSseParser parser = new OpenAiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed("data: {\"choices\":[{\"delta\":{\"content\":\"a\"}}]}", events::add);
        parser.finish(events::add);

        assertThat(events).hasSize(2);
        assertThat(events.get(1)).isInstanceOf(AiStreamEvent.Completed.class);
    }

    @Test
    void ignoresMalformedAndNonDataLines() {
        OpenAiSseParser parser = new OpenAiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed("event: ping", events::add);
        parser.feed("data: {not-json", events::add);
        parser.feed("data:", events::add);
        parser.feed("data: {\"choices\":[]}", events::add);
        parser.feed(null, events::add);

        assertThat(events).isEmpty();
    }

    @Test
    void upstreamErrorObjectMapsToBadResponse() {
        OpenAiSseParser parser = new OpenAiSseParser(mapper);

        assertThatThrownBy(() -> parser.feed(
                "data: {\"error\":{\"message\":\"bad request\"}}", event -> { }))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    // ---- UT-OPENAI-002 ----

    @Test
    void requestBodyIncludesStreamOptionsAndModel() throws Exception {
        OpenAiRequestBuilder builder = new OpenAiRequestBuilder(mapper);
        String body = builder.buildBody(config(Map.of()),
                new AiChatRequest(List.of(AiChatRequest.ChatMessage.user("hi")), 0.3, 512, true));

        var root = mapper.readTree(body);
        assertThat(root.path("model").asText()).isEqualTo("deepseek-chat");
        assertThat(root.path("stream").asBoolean()).isTrue();
        assertThat(root.path("stream_options").path("include_usage").asBoolean()).isTrue();
        assertThat(root.path("temperature").asDouble()).isEqualTo(0.3);
        assertThat(root.path("max_tokens").asInt()).isEqualTo(512);
        assertThat(root.path("messages").get(0).path("role").asText()).isEqualTo("user");
        assertThat(root.path("messages").get(0).path("content").asText()).isEqualTo("hi");
    }

    @Test
    void requestBodyOmitsMaxTokensWhenUnset() throws Exception {
        OpenAiRequestBuilder builder = new OpenAiRequestBuilder(mapper);
        ProviderRuntimeConfig cfg = new ProviderRuntimeConfig(
                1L, "openai", ProviderProtocol.OPENAI_COMPATIBLE, "https://api.openai.com/v1",
                "sk-x-1234", "gpt-4o", Map.of(), null, null);

        String body = builder.buildBody(cfg, AiChatRequest.singleUser("hi", null, null));
        var root = mapper.readTree(body);

        assertThat(root.has("max_tokens")).isFalse();
        assertThat(root.has("temperature")).isFalse();
    }

    @Test
    void headersMergeExtraHeadersButAuthorizationWinsLast() {
        OpenAiRequestBuilder builder = new OpenAiRequestBuilder(mapper);
        Map<String, String> headers = builder.buildHeaders(config(Map.of("X-Tenant", "team-a")));

        assertThat(headers).containsEntry("X-Tenant", "team-a");
        assertThat(headers.get("Authorization")).isEqualTo("Bearer sk-test-key-1234");
        assertThat(headers.get("Accept")).isEqualTo("text/event-stream");
    }

    @Test
    void forbiddenAuthHeaderRejected() {
        OpenAiRequestBuilder builder = new OpenAiRequestBuilder(mapper);

        assertThatThrownBy(() -> builder.buildHeaders(config(Map.of("Authorization", "Bearer leaked"))))
                .isInstanceOf(com.interviewcopilot.common.error.BusinessException.class)
                .hasMessageContaining("附加头");
        assertThatThrownBy(() -> builder.buildHeaders(config(Map.of("x-api-key", "leaked"))))
                .isInstanceOf(com.interviewcopilot.common.error.BusinessException.class);
    }

    @Test
    void errorMappingCoversBaselineTable() {
        assertThat(OpenAiErrorMapper.fromStatus(401, null, null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED);
        assertThat(OpenAiErrorMapper.fromStatus(403, null, null).retryable()).isFalse();

        AiProviderException limited = OpenAiErrorMapper.fromStatus(429, null, 3000L);
        assertThat(limited.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
        assertThat(limited.retryable()).isTrue();
        assertThat(limited.retryAfterMs()).isEqualTo(3000L);

        AiProviderException server = OpenAiErrorMapper.fromStatus(500, null, null);
        assertThat(server.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_CONNECT_FAILED);
        assertThat(server.retryable()).isTrue();

        assertThat(OpenAiErrorMapper.fromStatus(504, null, null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_TIMEOUT);
        assertThat(OpenAiErrorMapper.fromStatus(400, "invalid json body", null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE);
        // 400 + token 关键词 → 上下文超限
        assertThat(OpenAiErrorMapper.fromStatus(400,
                "This model's maximum context length is 8192 tokens", null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_CONTEXT_TOO_LONG);
        assertThat(OpenAiErrorMapper.fromStatus(400, "上下文超限", null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_CONTEXT_TOO_LONG);
    }

    @Test
    void mappedExceptionNeverContainsUpstreamBody() {
        AiProviderException mapped = OpenAiErrorMapper.fromStatus(
                401, "{\"error\":{\"message\":\"Incorrect API key provided: sk-abc123\"}}", null);

        assertThat(mapped.getMessage()).doesNotContain("sk-abc123").doesNotContain("Incorrect API key");
    }

    @Test
    void networkErrorMapping() {
        assertThat(OpenAiErrorMapper.fromNetworkError("HttpTimeoutException").errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_TIMEOUT);
        assertThat(OpenAiErrorMapper.fromNetworkError("ConnectException").errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_CONNECT_FAILED);
    }
}
