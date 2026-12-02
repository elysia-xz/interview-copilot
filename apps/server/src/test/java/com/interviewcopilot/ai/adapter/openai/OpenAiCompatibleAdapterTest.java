package com.interviewcopilot.ai.adapter.openai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.TimeoutPolicy;
import com.interviewcopilot.ai.adapter.OpenAiCompatibleAdapter;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.config.AppProperties;
import com.interviewcopilot.common.error.ErrorCode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * IT-OPENAI-001：{@code HttpServer} 桩上的流式全链路（含 reasoning/usage/finishReason/取消/错误码）。
 */
class OpenAiCompatibleAdapterTest {

    private HttpServer server;
    private final AtomicInteger chatRequests = new AtomicInteger();
    private final AtomicInteger modelRequests = new AtomicInteger();
    private final List<String> receivedAuth = new ArrayList<>();
    private final List<String> receivedBodies = new ArrayList<>();

    private final ObjectMapper mapper = new ObjectMapper();

    @AfterEach
    void tearDown() {
        stopServer();
    }

    private static TimeoutPolicy fastTimeouts() {
        AppProperties properties = new AppProperties();
        properties.getAi().setConnectTimeoutMs(1_000);
        properties.getAi().setFirstByteTimeoutMs(2_000);
        properties.getAi().setIdleTimeoutMs(1_500);
        properties.getAi().setTotalTimeoutMs(5_000);
        return new TimeoutPolicy(properties);
    }

    private OpenAiCompatibleAdapter adapter() {
        return new OpenAiCompatibleAdapter(mapper, fastTimeouts());
    }

    private String startServer(SseHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            receivedAuth.add(exchange.getRequestHeaders().getFirst("Authorization"));
            if (path.endsWith("/models")) {
                modelRequests.incrementAndGet();
                handler.handleModels(exchange);
                return;
            }
            chatRequests.incrementAndGet();
            receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            handler.handleChat(exchange);
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1";
    }

    private void stopServer() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private static void writeSse(HttpExchange exchange, String... lines) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream;charset=UTF-8");
        exchange.getResponseHeaders().add("Cache-Control", "no-cache");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            for (String line : lines) {
                out.write((line + "\n\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        }
    }

    private static ProviderRuntimeConfig config(String baseUrl) {
        return new ProviderRuntimeConfig(
                2L, "deepseek", ProviderProtocol.OPENAI_COMPATIBLE, baseUrl,
                "sk-integration-key-9999", "deepseek-chat", Map.of(), 0.7, 256);
    }

    private interface SseHandler {
        void handleChat(HttpExchange exchange) throws IOException;

        default void handleModels(HttpExchange exchange) throws IOException {
            byte[] body = "{\"data\":[{\"id\":\"deepseek-chat\"},{\"id\":\"deepseek-reasoner\"}]}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    // ---- 正常流 ----

    @Test
    void streamsContentThenUsageThenCompleted() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "data: {\"choices\":[{\"delta\":{\"content\":\"JVM\"}}]}",
                        "data: {\"choices\":[{\"delta\":{\"content\":\" 内存模型\"}}]}",
                        "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],"
                                + "\"usage\":{\"prompt_tokens\":20,\"completion_tokens\":8}}",
                        "data: [DONE]");
            }
        });

        List<AiStreamEvent> events = new ArrayList<>();
        adapter().streamChat(config(baseUrl), AiChatRequest.singleUser("hi", 0.7, 128),
                events::add, new CancellationToken("req-1"));

        String text = events.stream()
                .filter(e -> e instanceof AiStreamEvent.TextDelta)
                .map(e -> ((AiStreamEvent.TextDelta) e).content())
                .reduce("", String::concat);
        assertThat(text).isEqualTo("JVM 内存模型");

        assertThat(events).anySatisfy(e -> {
            assertThat(e).isInstanceOf(AiStreamEvent.Usage.class);
            assertThat(((AiStreamEvent.Usage) e).promptTokens()).isEqualTo(20);
            assertThat(((AiStreamEvent.Usage) e).estimated()).isFalse();
        });
        assertThat(events.get(events.size() - 1)).isInstanceOf(AiStreamEvent.Completed.class);
        assertThat(((AiStreamEvent.Completed) events.get(events.size() - 1)).finishReason())
                .isEqualTo("stop");
        assertThat(receivedAuth).contains("Bearer sk-integration-key-9999");
        assertThat(receivedBodies.get(0)).contains("\"stream_options\"").contains("\"include_usage\":true");
    }

    @Test
    void emitsReasoningDeltaSeparately() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"先分析\"}}]}",
                        "data: {\"choices\":[{\"delta\":{\"content\":\"结论\"}}]}",
                        "data: [DONE]");
            }
        });

        List<AiStreamEvent> events = new ArrayList<>();
        adapter().streamChat(config(baseUrl), AiChatRequest.singleUser("q", null, null),
                events::add, new CancellationToken("req-2"));

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.ReasoningDelta).hasSize(1);
        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.TextDelta).hasSize(1);
    }

    @Test
    void finishReasonLengthIsPreservedWithoutUsage() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "data: {\"choices\":[{\"delta\":{\"content\":\"截断\"},\"finish_reason\":\"length\"}]}",
                        "data: [DONE]");
            }
        });

        List<AiStreamEvent> events = new ArrayList<>();
        adapter().streamChat(config(baseUrl), AiChatRequest.singleUser("q", null, null),
                events::add, new CancellationToken("req-3"));

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).isEmpty();
        assertThat(((AiStreamEvent.Completed) events.get(events.size() - 1)).finishReason())
                .isEqualTo("length");
    }

    // ---- 错误映射 ----

    @Test
    void unauthorizedMapsToAuthFailedWithoutLeakingBody() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) throws IOException {
                byte[] body = "{\"error\":{\"message\":\"Incorrect API key provided: sk-leaked-123\"}}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(401, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("req-4")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED);
                    assertThat(ex.retryable()).isFalse();
                    assertThat(ex.getMessage()).doesNotContain("sk-leaked-123");
                });
    }

    @Test
    void rateLimitCarriesRetryAfter() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) throws IOException {
                exchange.getResponseHeaders().add("Retry-After", "2");
                exchange.sendResponseHeaders(429, -1);
                exchange.close();
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("req-5")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
                    assertThat(ex.retryable()).isTrue();
                    assertThat(ex.retryAfterMs()).isEqualTo(2000L);
                });
    }

    @Test
    void serverErrorIsRetryable() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) throws IOException {
                exchange.sendResponseHeaders(500, -1);
                exchange.close();
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("req-6")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_CONNECT_FAILED);
                    assertThat(ex.retryable()).isTrue();
                });
    }

    @Test
    void malformedJsonLinesAreTolerated() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "data: {not-json",
                        "data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}",
                        "data: [DONE]");
            }
        });

        List<AiStreamEvent> events = new ArrayList<>();
        adapter().streamChat(config(baseUrl), AiChatRequest.singleUser("q", null, null),
                events::add, new CancellationToken("req-7"));

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.TextDelta)
                .extracting(e -> ((AiStreamEvent.TextDelta) e).content())
                .containsExactly("ok");
    }

    // ---- 取消 ----

    @Test
    void cancellationStopsReadingUpstream() throws Exception {
        AtomicBoolean finishedStreaming = new AtomicBoolean(false);
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) throws IOException {
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream out = exchange.getResponseBody()) {
                    for (int i = 0; i < 50; i++) {
                        out.write(("data: {\"choices\":[{\"delta\":{\"content\":\"c" + i + "\"}}]}\n\n")
                                .getBytes(StandardCharsets.UTF_8));
                        out.flush();
                        Thread.sleep(40);
                    }
                    finishedStreaming.set(true);
                } catch (InterruptedException | IOException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        });

        CancellationToken token = new CancellationToken("req-8");
        List<AiStreamEvent> events = new ArrayList<>();
        long startedAt = System.currentTimeMillis();

        Thread canceller = new Thread(() -> {
            try {
                Thread.sleep(150);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            token.cancel();
        });
        canceller.setDaemon(true);
        canceller.start();

        adapter().streamChat(config(baseUrl), AiChatRequest.singleUser("q", null, null),
                events::add, token);

        long elapsed = System.currentTimeMillis() - startedAt;
        // 取消后立即返回（远小于完整 50×40ms=2s）
        assertThat(elapsed).isLessThan(1_500);
        assertThat(token.isCancelled()).isTrue();
        assertThat(events.size()).isLessThan(50);
    }

    // ---- 探测与模型列表 ----

    @Test
    void testConnectionUsesModelListOnly() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) {
                // 不应被调用
            }
        });

        var result = adapter().testConnection(config(baseUrl));

        assertThat(result.ok()).isTrue();
        assertThat(result.modelKeys()).containsExactly("deepseek-chat", "deepseek-reasoner");
        assertThat(modelRequests.get()).isEqualTo(1);
        assertThat(chatRequests.get()).as("探测不应产生对话请求").isZero();
    }

    @Test
    void listModelsParsesDataArray() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) {
                // 不涉及
            }
        });

        var models = adapter().listModels(config(baseUrl));

        assertThat(models).extracting(m -> m.modelKey())
                .containsExactly("deepseek-chat", "deepseek-reasoner");
    }

    @Test
    void listModelsUnauthorizedMapsToAuthFailed() throws Exception {
        String baseUrl = startServer(new SseHandler() {
            @Override
            public void handleChat(HttpExchange exchange) {
                // 不涉及
            }

            @Override
            public void handleModels(HttpExchange exchange) throws IOException {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
            }
        });

        assertThatThrownBy(() -> adapter().listModels(config(baseUrl)))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED));
    }

    @Test
    void protocolIsOpenAiCompatible() {
        assertThat(adapter().protocol()).isEqualTo(ProviderProtocol.OPENAI_COMPATIBLE);
    }
}
