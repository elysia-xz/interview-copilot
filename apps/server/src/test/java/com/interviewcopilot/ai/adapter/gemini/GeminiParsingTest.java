package com.interviewcopilot.ai.adapter.gemini;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-GEMINI-001/002：分片解析、parts 合并、usage/finishReason 映射、URL/头/体组装与错误映射。
 */
class GeminiParsingTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private static ProviderRuntimeConfig config(Map<String, String> headers) {
        return new ProviderRuntimeConfig(
                4L, "gemini", ProviderProtocol.GEMINI,
                "https://generativelanguage.googleapis.com/v1beta",
                "AIza-test-key-1234", "gemini-2.5-pro", headers, 0.6, 2048);
    }

    private static String block(String text, String finishReason, String usage) {
        StringBuilder sb = new StringBuilder("data: {\"candidates\":[");
        sb.append("{\"content\":{\"parts\":[{\"text\":\"").append(text).append("\"}],\"role\":\"model\"}");
        if (finishReason != null) {
            sb.append(",\"finishReason\":\"").append(finishReason).append("\"");
        }
        sb.append(",\"index\":0}");
        if (usage != null) {
            sb.append("],").append(usage);
        } else {
            sb.append("]");
        }
        sb.append("}");
        return sb.toString();
    }

    // ---- UT-GEMINI-001 ----

    @Test
    void concatenatesPartsAcrossChunks() {
        GeminiSseParser parser = new GeminiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed(block("JVM 内存模型", null, null), events::add);
        parser.feed(block("定义了线程可见性。", "STOP",
                "\"usageMetadata\":{\"promptTokenCount\":123,\"candidatesTokenCount\":45,\"totalTokenCount\":168}"),
                events::add);

        String text = events.stream()
                .filter(e -> e instanceof AiStreamEvent.TextDelta)
                .map(e -> ((AiStreamEvent.TextDelta) e).content())
                .reduce("", String::concat);
        assertThat(text).isEqualTo("JVM 内存模型定义了线程可见性。");

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).hasSize(1);
        AiStreamEvent.Usage usage = (AiStreamEvent.Usage) events.stream()
                .filter(e -> e instanceof AiStreamEvent.Usage).findFirst().orElseThrow();
        assertThat(usage.promptTokens()).isEqualTo(123);
        assertThat(usage.completionTokens()).isEqualTo(45);
        assertThat(usage.estimated()).isFalse();

        assertThat(events.get(events.size() - 1)).isInstanceOf(AiStreamEvent.Completed.class);
        assertThat(((AiStreamEvent.Completed) events.get(events.size() - 1)).finishReason())
                .isEqualTo("stop");
        assertThat(parser.isDone()).isTrue();
    }

    @Test
    void maxTokensMapsToLength() {
        GeminiSseParser parser = new GeminiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed(block("截断内容", "MAX_TOKENS", null), events::add);

        assertThat(((AiStreamEvent.Completed) events.get(events.size() - 1)).finishReason())
                .isEqualTo("length");
    }

    @Test
    void multiplePartsInOneChunkAreAllEmitted() {
        GeminiSseParser parser = new GeminiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"A\"},{\"text\":\"B\"}]}}]}",
                events::add);

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.TextDelta)
                .extracting(e -> ((AiStreamEvent.TextDelta) e).content())
                .containsExactly("A", "B");
    }

    @Test
    void usageTakesLastOccurrenceOnly() {
        GeminiSseParser parser = new GeminiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed(block("x", null, "\"usageMetadata\":{\"promptTokenCount\":10,\"candidatesTokenCount\":1}"),
                events::add);
        parser.feed(block("y", "STOP", "\"usageMetadata\":{\"promptTokenCount\":10,\"candidatesTokenCount\":22}"),
                events::add);

        AiStreamEvent.Usage usage = (AiStreamEvent.Usage) events.stream()
                .filter(e -> e instanceof AiStreamEvent.Usage).findFirst().orElseThrow();
        assertThat(usage.completionTokens()).isEqualTo(22);
        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).hasSize(1);
    }

    @Test
    void safetyBeforeAnyContentThrowsBadResponse() {
        GeminiSseParser parser = new GeminiSseParser(mapper);

        assertThatThrownBy(() -> parser.feed(block("", "SAFETY", null), e -> { }))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    @Test
    void safetyAfterPartialContentCompletesButMarksBlocked() {
        AtomicInteger warnings = new AtomicInteger();
        GeminiSseParser parser = new GeminiSseParser(mapper, warnings::incrementAndGet);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed(block("部分内容", null, null), events::add);
        parser.feed(block("", "SAFETY", null), events::add);

        assertThat(warnings.get()).isEqualTo(1);
        assertThat(parser.blocked()).isTrue();
        assertThat(parser.blockedReason()).isEqualTo("SAFETY");
        assertThat(((AiStreamEvent.Completed) events.get(events.size() - 1)).finishReason())
                .isEqualTo("stop");
    }

    @Test
    void promptBlockedMapsToBadResponse() {
        GeminiSseParser parser = new GeminiSseParser(mapper);

        assertThatThrownBy(() -> parser.feed(
                "data: {\"promptFeedback\":{\"blockReason\":\"SAFETY\"}}", e -> { }))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    @Test
    void streamWithoutFinishReasonButWithContentIsInterrupted() {
        GeminiSseParser parser = new GeminiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();
        parser.feed(block("有内容但没结束标记", null, null), events::add);

        assertThatThrownBy(() -> parser.finishIfNeeded(events::add))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_STREAM_INTERRUPTED));
    }

    @Test
    void malformedAndNonDataLinesTolerated() {
        GeminiSseParser parser = new GeminiSseParser(mapper);
        List<AiStreamEvent> events = new ArrayList<>();

        parser.feed(": keep-alive", events::add);
        parser.feed("data: {broken", events::add);
        parser.feed("data:", events::add);
        parser.feed(null, events::add);

        assertThat(events).isEmpty();
    }

    // ---- UT-GEMINI-002 ----

    @Test
    void streamUrlStripsModelsPrefixAndAddsAltSse() {
        String url = GeminiRequestBuilder.streamUrl(
                "https://generativelanguage.googleapis.com/v1beta/", "models/gemini-2.5-pro");

        assertThat(url).isEqualTo(
                "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-pro"
                        + ":streamGenerateContent?alt=sse");
        // 不应出现双 models/ 前缀
        assertThat(url).doesNotContain("/models/models/");
    }

    @Test
    void streamUrlEncodesSpecialCharacters() {
        String url = GeminiRequestBuilder.streamUrl("https://x.example.com/v1beta", "gemini 2.5/pro");
        assertThat(url).contains("gemini%202.5%2Fpro");
    }

    @Test
    void modelsUrlIsModelsEndpoint() {
        assertThat(GeminiRequestBuilder.modelsUrl("https://x.example.com/v1beta/"))
                .isEqualTo("https://x.example.com/v1beta/models");
    }

    @Test
    void bodyMapsSystemInstructionContentsAndGenerationConfig() throws Exception {
        GeminiRequestBuilder builder = new GeminiRequestBuilder(mapper);
        AiChatRequest request = new AiChatRequest(List.of(
                AiChatRequest.ChatMessage.system("你是面试教练"),
                AiChatRequest.ChatMessage.user("问题一"),
                AiChatRequest.ChatMessage.assistant("答案一"),
                AiChatRequest.ChatMessage.user("问题二")), 0.6, 1024, true);

        var root = mapper.readTree(builder.buildBody(config(Map.of()), request));

        assertThat(root.path("systemInstruction").path("parts").get(0).path("text").asText())
                .isEqualTo("你是面试教练");
        var contents = root.path("contents");
        assertThat(contents).hasSize(3);
        assertThat(contents.get(0).path("role").asText()).isEqualTo("user");
        assertThat(contents.get(1).path("role").asText()).isEqualTo("model");
        assertThat(contents.get(2).path("role").asText()).isEqualTo("user");
        assertThat(root.path("generationConfig").path("temperature").asDouble()).isEqualTo(0.6);
        assertThat(root.path("generationConfig").path("maxOutputTokens").asInt()).isEqualTo(1024);
        // 模型名不进 body（只在 URL）
        assertThat(root.has("model")).isFalse();
        assertThat(root.has("stream")).isFalse();
    }

    @Test
    void consecutiveSameRoleMessagesMergeIntoOneContent() throws Exception {
        GeminiRequestBuilder builder = new GeminiRequestBuilder(mapper);
        AiChatRequest request = new AiChatRequest(List.of(
                AiChatRequest.ChatMessage.user("第一段"),
                AiChatRequest.ChatMessage.user("第二段")), null, null, true);

        var root = mapper.readTree(builder.buildBody(config(Map.of()), request));
        var contents = root.path("contents");

        assertThat(contents).hasSize(1);
        assertThat(contents.get(0).path("parts")).hasSize(2);
    }

    @Test
    void headersCarryGoogleApiKey() {
        GeminiRequestBuilder builder = new GeminiRequestBuilder(mapper);
        Map<String, String> headers = builder.buildHeaders(config(Map.of("X-Tenant", "t1")));

        assertThat(headers.get("x-goog-api-key")).isEqualTo("AIza-test-key-1234");
        assertThat(headers).containsEntry("X-Tenant", "t1");
    }

    @Test
    void forbiddenAuthHeadersRejected() {
        GeminiRequestBuilder builder = new GeminiRequestBuilder(mapper);
        assertThatThrownBy(() -> builder.buildHeaders(config(Map.of("x-goog-api-key", "leaked"))))
                .isInstanceOf(com.interviewcopilot.common.error.BusinessException.class);
        assertThatThrownBy(() -> builder.buildHeaders(config(Map.of("Authorization", "Bearer x"))))
                .isInstanceOf(com.interviewcopilot.common.error.BusinessException.class);
    }

    @Test
    void errorMappingCoversGeminiStatuses() {
        // Gemini 对无效 Key 返回 400 + "API key not valid"
        assertThat(GeminiErrorMapper.fromStatus(400, "{\"error\":{\"message\":\"API key not valid\"}}", null)
                .errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED);
        assertThat(GeminiErrorMapper.fromStatus(403, null, null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED);
        assertThat(GeminiErrorMapper.fromStatus(429, null, 2000L).retryAfterMs()).isEqualTo(2000L);
        assertThat(GeminiErrorMapper.fromStatus(500, null, null).retryable()).isTrue();
        assertThat(GeminiErrorMapper.fromStatus(504, null, null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_TIMEOUT);
        assertThat(GeminiErrorMapper.fromStatus(400, "invalid argument", null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE);
        assertThat(GeminiErrorMapper.fromStatus(400, "token count exceeds limit", null).errorCode())
                .isEqualTo(ErrorCode.AI_PROVIDER_CONTEXT_TOO_LONG);
        // 映射异常不含 Key
        assertThat(GeminiErrorMapper.fromStatus(400, "API key not valid: AIza-leaked-999", null)
                .getMessage()).doesNotContain("AIza-leaked-999");
    }
}
