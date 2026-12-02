package com.interviewcopilot.ai.adapter.anthropic;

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
import com.interviewcopilot.ai.adapter.AnthropicAdapter;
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
 * IT-ANTHROPIC-001：桩上游的流式全链路、请求头断言、错误与取消路径。
 */
class AnthropicAdapterTest {

    private HttpServer server;
    private final AtomicInteger messageRequests = new AtomicInteger();
    private final AtomicInteger modelRequests = new AtomicInteger();
    private final List<String> receivedApiKeys = new ArrayList<>();
    private final List<String> receivedVersions = new ArrayList<>();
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
        properties.getAi().setIdleTimeoutMs(1_500);
        properties.getAi().setTotalTimeoutMs(5_000);
        return new TimeoutPolicy(properties);
    }

    private AnthropicAdapter adapter() {
        return new AnthropicAdapter(mapper, fastTimeouts());
    }

    private String startServer(Handler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            receivedApiKeys.add(exchange.getRequestHeaders().getFirst("x-api-key"));
            receivedVersions.add(exchange.getRequestHeaders().getFirst("anthropic-version"));
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/models")) {
                modelRequests.incrementAndGet();
                handler.handleModels(exchange);
                return;
            }
            messageRequests.incrementAndGet();
            receivedBodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            handler.handleMessages(exchange);
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static ProviderRuntimeConfig config(String baseUrl) {
        return new ProviderRuntimeConfig(
                3L, "anthropic", ProviderProtocol.ANTHROPIC, baseUrl,
                "sk-ant-integration-9999", "claude-3-5-sonnet", Map.of(), 0.5, 1024);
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
        void handleMessages(HttpExchange exchange) throws IOException;

        default void handleModels(HttpExchange exchange) throws IOException {
            byte[] body = "{\"data\":[{\"id\":\"claude-3-5-sonnet\",\"display_name\":\"Claude 3.5 Sonnet\"},"
                    .concat("{\"id\":\"claude-3-haiku\"}]}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    @Test
    void streamsTextReasoningAndMergedUsage() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleMessages(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "event: message_start\ndata: {\"type\":\"message_start\",\"message\":{\"usage\":{\"input_tokens\":30}}}",
                        "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"thinking_delta\",\"thinking\":\"分析\"}}",
                        "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"答案\"}}",
                        "event: message_delta\ndata: {\"type\":\"message_delta\",\"usage\":{\"output_tokens\":14}}",
                        "event: message_stop\ndata: {\"type\":\"message_stop\"}");
            }
        });

        List<AiStreamEvent> events = new ArrayList<>();
        adapter().streamChat(config(baseUrl),
                new AiChatRequest(List.of(
                        AiChatRequest.ChatMessage.system("系统提示"),
                        AiChatRequest.ChatMessage.user("问")), 0.5, 1024, true),
                events::add, new CancellationToken("a-1"));

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.TextDelta)
                .extracting(e -> ((AiStreamEvent.TextDelta) e).content()).containsExactly("答案");
        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.ReasoningDelta).hasSize(1);
        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).hasSize(1);
        AiStreamEvent.Usage usage = (AiStreamEvent.Usage) events.stream()
                .filter(e -> e instanceof AiStreamEvent.Usage).findFirst().orElseThrow();
        assertThat(usage.promptTokens()).isEqualTo(30);
        assertThat(usage.completionTokens()).isEqualTo(14);
        assertThat(events.get(events.size() - 1)).isInstanceOf(AiStreamEvent.Completed.class);

        // 请求头断言
        assertThat(receivedApiKeys).contains("sk-ant-integration-9999");
        assertThat(receivedVersions).contains("2023-06-01");
        // system 抽取到顶层
        var body = mapper.readTree(receivedBodies.get(0));
        assertThat(body.path("system").asText()).isEqualTo("系统提示");
        assertThat(body.path("messages")).hasSize(1);
    }

    @Test
    void missingMessageStopStillCompletes() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleMessages(HttpExchange exchange) throws IOException {
                writeSse(exchange,
                        "event: content_block_delta\ndata: {\"type\":\"content_block_delta\",\"delta\":{\"type\":\"text_delta\",\"text\":\"a\"}}");
            }
        });

        List<AiStreamEvent> events = new ArrayList<>();
        adapter().streamChat(config(baseUrl), AiChatRequest.singleUser("q", null, null),
                events::add, new CancellationToken("a-2"));

        assertThat(events.get(events.size() - 1)).isInstanceOf(AiStreamEvent.Completed.class);
    }

    @Test
    void unauthorizedMapsToAuthFailedWithoutLeaking() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleMessages(HttpExchange exchange) throws IOException {
                byte[] body = "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\","
                        .concat("\"message\":\"invalid x-api-key sk-ant-leaked\"}}")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(401, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("a-3")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED);
                    assertThat(ex.getMessage()).doesNotContain("sk-ant-leaked");
                });
    }

    @Test
    void overloadedStatus529MapsToRateLimited() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleMessages(HttpExchange exchange) throws IOException {
                exchange.sendResponseHeaders(529, -1);
                exchange.close();
            }
        });

        assertThatThrownBy(() -> adapter().streamChat(config(baseUrl),
                AiChatRequest.singleUser("q", null, null), e -> { }, new CancellationToken("a-4")))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
                    assertThat(ex.retryable()).isTrue();
                });
    }

    @Test
    void cancellationStopsConsuming() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleMessages(HttpExchange exchange) throws IOException {
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream out = exchange.getResponseBody()) {
                    for (int i = 0; i < 50; i++) {
                        out.write(("event: content_block_delta\ndata: {\"type\":\"content_block_delta\","
                                + "\"delta\":{\"type\":\"text_delta\",\"text\":\"c" + i + "\"}}\n\n")
                                .getBytes(StandardCharsets.UTF_8));
                        out.flush();
                        Thread.sleep(40);
                    }
                } catch (InterruptedException | IOException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        });

        CancellationToken token = new CancellationToken("a-5");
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
    void testConnectionUsesModelsEndpointOnly() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleMessages(HttpExchange exchange) {
                // 不应被调用
            }
        });

        var result = adapter().testConnection(config(baseUrl));

        assertThat(result.ok()).isTrue();
        assertThat(result.modelKeys()).contains("claude-3-5-sonnet", "claude-3-haiku");
        assertThat(modelRequests.get()).isEqualTo(1);
        assertThat(messageRequests.get()).as("探测不应产生对话请求").isZero();
    }

    @Test
    void listModelsUnsupportedMapsToBadResponse() throws Exception {
        String baseUrl = startServer(new Handler() {
            @Override
            public void handleMessages(HttpExchange exchange) {
                // 不涉及
            }

            @Override
            public void handleModels(HttpExchange exchange) throws IOException {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
            }
        });

        assertThatThrownBy(() -> adapter().listModels(config(baseUrl)))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    @Test
    void protocolIsAnthropic() {
        assertThat(adapter().protocol()).isEqualTo(ProviderProtocol.ANTHROPIC);
    }
}
