package com.interviewcopilot.ai.adapter.gemini;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.TimeoutPolicy;
import com.interviewcopilot.ai.adapter.GeminiAdapter;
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
 * IT-GEMINI-001：桩上游的流式全链路、URL/头断言、SAFETY、超时与取消。
 */
class GeminiAdapterTest {

    private HttpServer server;
    private final AtomicInteger streamRequests = new AtomicInteger();
    private final AtomicInteger modelRequests = new AtomicInteger();
    private final List<String> receivedPaths = new ArrayList<>();
    private final List<String> receivedQuery = new ArrayList<>();
    private final List<String> receivedKeys = new ArrayList<>();
    private final List<String> receivedBodies = new ArrayList<>();
    private final ObjectMapper mapper = new ObjectMapper();

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private static TimeoutPolicy fastTimeouts() {
        AppProperties properties = new AppProperties();
        properties.getAi().setConnectTimeoutMs(1_000);
        properties.getAi().setFirstByteTimeoutMs(2_000);
        properties.getAi().setIdleTimeoutMs(1_200);
        properties.getAi().setTotalTimeoutMs(4_000);
        return new TimeoutPolicy(properties);
    }

    private GeminiAdapter adapter() {
        return new GeminiAdapter(mapper, fastTimeouts());
    }

    private String startServer(Handler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            receivedPaths.add(exchange.getRequestURI().getPath());
            receivedQuery.add(exchange.getRequestURI().getQuery());
            receivedKeys.add(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/models")) {
                modelRequests.incrementAndGet();
                handler.handleModels(exchange);
                return;
            }
            streamRequests.incrementAndGet();
            receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            handler.handleStream(exchange);
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/v1beta";
    }

    private static ProviderRuntimeConfig config(String baseUrl) {
        return new ProviderRuntimeConfig(
                4L, "gemini", ProviderProtocol.GEMINI, baseUrl,
                "AIza-integration-9999", "models/gemini-2.5-pro", Map.of(), 0.7, 1024);
    }

    private static void writeSse(HttpExchange exchange, String... chunks) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream;charset=UTF-8");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            for (String chunk : chunks) {
                out.write((chunk + "\n\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        }
    }

    private interface Handler {
        void handleStream(HttpExchange exchange) throws IOException;

        default void handleModels(HttpExchange exchange) throws IOException {
            byte[] body = ("{\"models\":[{\"name\":\"models/gemini-2.5-pro\",\"displayName\":\"Gemini 2.5 Pro\"},"
                    + "{\"name\":\"models/gemini-2.5-flash\"}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    @Test
    void streamsWithAltSseAndMergesUsage() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"JVM\"}],\"role\":\"model\"}}]}",
                        "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\" 内存\"}],\"role\":\"model\"},"
                                + "\"finishReason\":\"STOP\"}],"
                                + "\"usageMetadata\":{\"promptTokenCount\":50,\"candidatesTokenCount\":12}}");
            }
        });

        List<AiStreamEvent> events = new ArrayList<>();
        adapter().streamChat(config(baseUrl), AiChatRequest.singleUser("问", 0.7, 512),
                events::add, new CancellationToken("g-1"));

        String text = events.stream()
                .filter(e -> e instanceof AiStreamEvent.TextDelta)
                .map(e -> ((AiStreamEvent.TextDelta) e).content())
                .reduce("", String::concat);
        assertThat(text).isEqualTo("JVM 内存");
        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).hasSize(1);
        assertThat(((AiStreamEvent.Completed) events.get(events.size() - 1)).finishReason())
                .isEqualTo("stop");

        // URL 断言：含 :streamGenerateContent 与 alt=sse，且模型路径只有一层 models/
        String path = receivedPaths.get(0);
        assertThat(path).contains(":streamGenerateContent");
        assertThat(path).doesNotContain("/models/models/");
        assertThat(receivedQuery.get(0)).isEqualTo("alt=sse");
        // 请求头断言
        assertThat(receivedKeys).contains("AIza-integration-9999");
    }

    @Test
    void safetyAfterPartialContentStillCompletes() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"部分\"}]}}]}",
                        "data: {\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"SAFETY\"}]}");
            }
        });

        List<AiStreamEvent> events = new ArrayList<>();
        adapter().streamChat(config(baseUrl), AiChatRequest.singleUser("q", null, null),
                events::add, new CancellationToken("g-2"));

        assertThat(events.get(events.size() - 1)).isInstanceOf(AiStreamEvent.Completed.class);
    }

    @Test
    void safetyWithoutContentRaisesBadResponse() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "data: {\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"SAFETY\"}]}");
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("g-3")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    @Test
    void invalidApiKeyMapsToAuthFailedWithoutLeaking() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) throws IOException {
                byte[] body = ("{\"error\":{\"code\":400,\"message\":\"API key not valid. "
                        + "Please pass a valid API key.\",\"status\":\"INVALID_ARGUMENT\","
                        + "\"details\":[{\"key\":\"AIza-leaked-777\"}]}}").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(400, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("g-4")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED);
                    assertThat(ex.getMessage()).doesNotContain("AIza-leaked-777");
                });
    }

    @Test
    void rateLimitMapsRetryable() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) throws IOException {
                byte[] body = "{\"error\":{\"code\":429,\"status\":\"RESOURCE_EXHAUSTED\"}}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Retry-After", "3");
                exchange.sendResponseHeaders(429, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("g-5")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
                    assertThat(ex.retryable()).isTrue();
                    assertThat(ex.retryAfterMs()).isEqualTo(3000L);
                });
    }

    @Test
    void idleTimeoutRaisesTimeoutError() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) throws IOException {
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"a\"}]}}]}\n\n"
                            .getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    // 之后长时间不发送 → 触发空闲超时（1.2s）
                    Thread.sleep(3_000);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        });

        long startedAt = System.currentTimeMillis();
        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("g-6")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_TIMEOUT));
        assertThat(System.currentTimeMillis() - startedAt).isLessThan(3_000);
    }

    @Test
    void cancellationStopsConsuming() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) throws IOException {
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream out = exchange.getResponseBody()) {
                    for (int i = 0; i < 50; i++) {
                        out.write(("data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"c"
                                + i + "\"}]}}]}\n\n").getBytes(StandardCharsets.UTF_8));
                        out.flush();
                        Thread.sleep(40);
                    }
                } catch (InterruptedException | IOException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        });

        CancellationToken token = new CancellationToken("g-7");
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

        assertThat(System.currentTimeMillis() - startedAt).isLessThan(1_500);
        assertThat(token.isCancelled()).isTrue();
        assertThat(events.size()).isLessThan(50);
    }

    @Test
    void streamWithoutFinishReasonAndWithContentIsInterrupted() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "data: {\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"没有结束标记\"}]}}]}");
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("g-8")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_STREAM_INTERRUPTED));
    }

    @Test
    void listModelsStripsModelsPrefix() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) {
                // 不涉及
            }
        });

        var models = adapter().listModels(config(baseUrl));

        assertThat(models).extracting(m -> m.modelKey())
                .containsExactly("gemini-2.5-pro", "gemini-2.5-flash");
        assertThat(models.get(0).displayName()).isEqualTo("Gemini 2.5 Pro");
    }

    @Test
    void testConnectionUsesModelsEndpointOnly() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleStream(HttpExchange exchange) {
                // 不应被调用
            }
        });

        var result = adapter().testConnection(config(baseUrl));

        assertThat(result.ok()).isTrue();
        assertThat(result.modelKeys()).contains("gemini-2.5-pro");
        assertThat(modelRequests.get()).isEqualTo(1);
        assertThat(streamRequests.get()).as("探测不应产生流式请求").isZero();
    }

    @Test
    void protocolIsGemini() {
        assertThat(adapter().protocol()).isEqualTo(ProviderProtocol.GEMINI);
    }
}
