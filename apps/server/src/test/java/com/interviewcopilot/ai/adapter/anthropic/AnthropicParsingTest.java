package com.interviewcopilot.ai.adapter.anthropic;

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
 * UT-ANTHROPIC-001/002：事件解析、请求体/头组装、usage 合并去重、错误映射。
 */
class AnthropicParsingTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private static ProviderRuntimeConfig config(Map<String, String> headers) {
        return new ProviderRuntimeConfig(
                3L, "anthropic", ProviderProtocol.ANTHROPIC, "https://api.anthropic.com",
                "sk-ant-test-1234", "claude-3-5-sonnet", headers, 0.4, 2048);
    }

    private static void event(AnthropicEventParser parser, String type, String data, List<AiStreamEvent> events) {
        parser.feed("event: " + type, events::add);
        parser.feed("data: " + data, events::add);
    }

    @Test
    void parsesFullEventSequence() {
        AnthropicEventParser parser = new AnthropicEventParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        event(parser, "message_start",
                "{\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":25}}}", events);
        event(parser, "content_block_start",
                "{\"type\":\"content_block_start\",\"index\":0}", events);
        event(parser, "content_block_delta",
                "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"JVM\"}}", events);
        event(parser, "content_block_delta",
                "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\" 内存\"}}", events);
        event(parser, "message_delta",
                "{\"type\":\"message_delta\",\"delta\":{\"stop_reason\":\"end_turn\"},\"usage\":{\"output_tokens\":9}}", events);
        event(parser, "message_stop", "{\"type\":\"message_stop\"}", events);

        String text = events.stream()
                .filter(e -> e instanceof AiStreamEvent.TextDelta)
                .map(e -> ((AiStreamEvent.TextDelta) e).content())
                .reduce("", String::concat);
        assertThat(text).isEqualTo("JVM 内存");

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).hasSize(1);
        AiStreamEvent.Usage usage = (AiStreamEvent.Usage) events.stream()
                .filter(e -> e instanceof AiStreamEvent.Usage).findFirst().orElseThrow();
        assertThat(usage.promptTokens()).isEqualTo(25);
        assertThat(usage.completionTokens()).isEqualTo(9);
        assertThat(usage.estimated()).isFalse();

        assertThat(events.get(events.size() - 1)).isInstanceOf(AiStreamEvent.Completed.class);
        assertThat(((AiStreamEvent.Completed) events.get(events.size() - 1)).finishReason())
                .isEqualTo("stop");
        assertThat(parser.isDone()).isTrue();
    }

    @Test
    void thinkingDeltaMapsToReasoning() {
        AnthropicEventParser parser = new AnthropicEventParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        event(parser, "content_block_delta",
                "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"先拆解\"}}",
                events);
        event(parser, "content_block_delta",
                "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"答案\"}}", events);

        assertThat(events.get(0)).isInstanceOf(AiStreamEvent.ReasoningDelta.class);
        assertThat(((AiStreamEvent.ReasoningDelta) events.get(0)).content()).isEqualTo("先拆解");
        assertThat(events.get(1)).isInstanceOf(AiStreamEvent.TextDelta.class);
    }

    @Test
    void usageEmittedOnlyOnceEvenWithMultipleDeltas() {
        AnthropicEventParser parser = new AnthropicEventParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        event(parser, "message_start",
                "{\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":10}}}", events);
        event(parser, "message_delta",
                "{\"type\":\"message_delta\",\"usage\":{\"output_tokens\":3}}", events);
        event(parser, "message_delta",
                "{\"type\":\"message_delta\",\"usage\":{\"output_tokens\":8}}", events);
        event(parser, "message_stop", "{\"type\":\"message_stop\"}", events);

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).hasSize(1);
    }

    @Test
    void missingMessageStopCompletesViaFinishIfNeeded() {
        AnthropicEventParser parser = new AnthropicEventParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        event(parser, "content_block_delta",
                "{\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"x\"}}", events);
        parser.finishIfNeeded(events::add);

        assertThat(events.get(events.size() - 1)).isInstanceOf(AiStreamEvent.Completed.class);
        assertThat(parser.isDone()).isTrue();
    }

    @Test
    void errorEventMapsByType() {
        AnthropicEventParser overloaded = new AnthropicEventParser(mapper);
        assertThatThrownBy(() -> overloaded.feed(
                "data: {\"type\":\"error\",\"error\":{\"type\":\"overloaded_error\"}}", e -> { }))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
                    assertThat(ex.retryable()).isTrue();
                });

        AnthropicEventParser authError = new AnthropicEventParser(mapper);
        assertThatThrownBy(() -> authError.feed(
                "data: {\"type\":\"error\",\"error\":{\"type\":\"authentication_error\"}}", e -> { }))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED));
    }

    @Test
    void ignoresPingAndMalformedLines() {
        AnthropicEventParser parser = new AnthropicEventParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed(": keep-alive", events::add);
        parser.feed("data: {broken", events::add);
        parser.feed("", events::add);
        parser.feed(null, events::add);

        assertThat(events).isEmpty();
    }

    // ---- UT-ANTHROPIC-002 ----

    @Test
    void requestBodyHoistsSystemPromptAndRequiresMaxTokens() throws Exception {
        AnthropicRequestBuilder builder = new AnthropicRequestBuilder(mapper);
        AiChatRequest request = new AiChatRequest(List.of(
                AiChatRequest.ChatMessage.system("你是面试教练"),
                AiChatRequest.ChatMessage.user("解释 JVM")), 0.4, null, true);

        String body = builder.buildBody(config(Map.of()), request);
        var root = mapper.readTree(body);

        assertThat(root.path("model").asText()).isEqualTo("claude-3-5-sonnet");
        assertThat(root.path("stream").asBoolean()).isTrue();
        assertThat(root.path("system").asText()).isEqualTo("你是面试教练");
        assertThat(root.path("max_tokens").asInt()).isEqualTo(2048);
        assertThat(root.path("messages")).hasSize(1);
        assertThat(root.path("messages").get(0).path("role").asText()).isEqualTo("user");
        assertThat(root.path("temperature").asDouble()).isEqualTo(0.4);
    }

    @Test
    void defaultMaxTokensWhenUnset() throws Exception {
        AnthropicRequestBuilder builder = new AnthropicRequestBuilder(mapper);
        ProviderRuntimeConfig cfg = new ProviderRuntimeConfig(
                1L, "anthropic", ProviderProtocol.ANTHROPIC, "https://api.anthropic.com",
                "sk-ant-1234", "claude-3-haiku", Map.of(), null, null);

        var root = mapper.readTree(builder.buildBody(cfg, AiChatRequest.singleUser("hi", null, null)));
        assertThat(root.path("max_tokens").asInt())
                .isEqualTo(AnthropicRequestBuilder.DEFAULT_MAX_TOKENS);
    }

    @Test
    void headersIncludeApiKeyAndVersion() {
        AnthropicRequestBuilder builder = new AnthropicRequestBuilder(mapper);
        Map<String, String> headers = builder.buildHeaders(config(Map.of("X-Tenant", "t1")));

        assertThat(headers.get("x-api-key")).isEqualTo("sk-ant-test-1234");
        assertThat(headers.get("anthropic-version")).isEqualTo("2023-06-01");
        assertThat(headers).containsEntry("X-Tenant", "t1");
    }

    @Test
    void forbiddenHeadersRejectedIncludingVersionOverride() {
        AnthropicRequestBuilder builder = new AnthropicRequestBuilder(mapper);

        assertThatThrownBy(() -> builder.buildHeaders(config(Map.of("x-api-key", "leaked"))))
                .isInstanceOf(com.interviewcopilot.common.error.BusinessException.class);
        assertThatThrownBy(() -> builder.buildHeaders(config(Map.of("anthropic-version", "1999-01-01"))))
                .isInstanceOf(com.interviewcopilot.common.error.BusinessException.class)
                .hasMessageContaining("anthropic-version");
    }

    @Test
    void statusMappingCoversAnthropicSpecifics() {
        assertThat(AnthropicErrorMapper.fromStatus(401, null, null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED);
        assertThat(AnthropicErrorMapper.fromStatus(429, null, 1500L).retryAfterMs()).isEqualTo(1500L);
        // Anthropic 的 529 overloaded
        assertThat(AnthropicErrorMapper.fromStatus(529, null, null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
        assertThat(AnthropicErrorMapper.fromStatus(500, null, null).retryable()).isTrue();
        assertThat(AnthropicErrorMapper.fromStatus(504, null, null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_TIMEOUT);
        assertThat(AnthropicErrorMapper.fromStatus(400, "prompt is too long: 250000 tokens", null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_CONTEXT_TOO_LONG);
        assertThat(AnthropicErrorMapper.fromStatus(400, "invalid request", null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE);
    }
}
