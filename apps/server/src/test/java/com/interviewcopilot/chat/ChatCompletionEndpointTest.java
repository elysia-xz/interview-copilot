package com.interviewcopilot.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.provider.ProviderService;
import com.interviewcopilot.support.StubCredentialService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * IT-SSE-001 / UT-SSE-002：{@code POST /chat/completions} 端到端（桩上游）。
 *
 * <p>覆盖：正常流事件顺序、落库、ai_call_log、取消、重复 requestId、自动建会话、
 * 供应商/凭据错误、非流式模式、用量估算。
 */
@SpringBootTest(properties = {
        "app.ai.connect-timeout-ms=1000",
        "app.ai.first-byte-timeout-ms=2000",
        "app.ai.idle-timeout-ms=2000",
        "app.ai.total-timeout-ms=6000",
        "spring.main.allow-bean-definition-overriding=true"
})
@AutoConfigureMockMvc
@Import(StubCredentialService.Config.class)
@EnabledOnOs(OS.WINDOWS)
class ChatCompletionEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final String API_KEY = "sk-chat-secret-1234";

    private static HttpServer stub;
    private static String baseUrl;
    private static volatile String mode = "normal";
    private static final AtomicInteger chatHits = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProviderService providerService;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private StubCredentialService credentials;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private com.interviewcopilot.ai.CancellationTokenRegistry tokenRegistry;

    private final java.util.List<ProviderResponse> providers = new java.util.ArrayList<>();

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", ChatCompletionEndpointTest::handle);
        stub.setExecutor(Executors.newFixedThreadPool(8));
        stub.start();
        baseUrl = "http://127.0.0.1:" + stub.getAddress().getPort() + "/v1";
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    private static void handle(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestURI().getPath().endsWith("/chat/completions")) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        chatHits.incrementAndGet();
        switch (mode) {
            case "auth" -> {
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
            }
            case "slow" -> {
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream out = exchange.getResponseBody()) {
                    for (int i = 0; i < 60; i++) {
                        out.write(("data: {\"choices\":[{\"delta\":{\"content\":\"c" + i + "\"}}]}\n\n")
                                .getBytes(StandardCharsets.UTF_8));
                        out.flush();
                        Thread.sleep(50);
                    }
                } catch (InterruptedException | IOException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            default -> {
                exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
                exchange.sendResponseHeaders(200, 0);
                try (OutputStream out = exchange.getResponseBody()) {
                    write(out, "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"先分析\"}}]}");
                    write(out, "data: {\"choices\":[{\"delta\":{\"content\":\"JVM\"}}]}");
                    write(out, "data: {\"choices\":[{\"delta\":{\"content\":\" 内存模型\"}}]}");
                    write(out, "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}],"
                            + "\"usage\":{\"prompt_tokens\":30,\"completion_tokens\":12}}");
                    write(out, "data: [DONE]");
                }
            }
        }
    }

    private static void write(OutputStream out, String line) throws IOException {
        out.write((line + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    @BeforeEach
    void setUp() {
        mode = "normal";
        chatHits.set(0);
        credentials.reset();
    }

    @AfterEach
    void tearDown() {
        // 本类不用 @Transactional（SSE 异步线程需要读到已提交数据），必须显式清理
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM ai_call_log");
        for (ProviderResponse provider : providers) {
            try {
                providerService.delete(provider.id());
            } catch (RuntimeException ignored) {
                // 已删除
            }
        }
        providers.clear();
    }

    private long createProvider(String code, String apiKey) {
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                code, "问答测试", "OPENAI_COMPATIBLE", baseUrl, apiKey, null, true, 940));
        providers.add(provider);
        // 请求里的 modelKey 必须真实存在且启用，否则 preflight 会以 404 拒绝
        jdbc.update("""
                INSERT INTO ai_model (provider_id, model_key, display_name, context_window,
                                      max_output_tokens, supports_stream, supports_reasoning,
                                      default_temperature, is_default, enabled, sort_order)
                VALUES (?, 'chat-model', 'Chat Model', 8192, 2048, 1, 0, 0.7, 1, 1, 0)
                """, provider.id());
        return provider.id();
    }

    private String body(String requestId, Long sessionId, long providerId, boolean stream) {
        String session = sessionId == null ? "null" : sessionId.toString();
        return """
                {"requestId":"%s","sessionId":%s,"question":"请解释 JVM 内存模型",
                 "providerId":%d,"modelKey":"chat-model","stream":%s}
                """.formatted(requestId, session, providerId, stream);
    }

    /** 服务端直接写响应流，MockMvc 会同步拿到完整 SSE 文本。 */
    private MvcResult performStreaming(String payload) throws Exception {
        return mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andReturn();
    }

    // ---- 正常流 ----

    @Test
    void streamsStartDeltasReasoningUsageDoneInOrder() throws Exception {
        String code = "chat-" + UUID.randomUUID().toString().substring(0, 8);
        long providerId = createProvider(code, API_KEY);

        MvcResult result = performStreaming(body("req-" + UUID.randomUUID(), null, providerId, true));
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(result.getResponse().getContentType()).contains("text/event-stream");
        assertThat(result.getResponse().getHeader("Cache-Control")).isEqualTo("no-cache");
        assertThat(result.getResponse().getHeader("X-Accel-Buffering")).isEqualTo("no");

        int start = body.indexOf("event: start");
        int reasoning = body.indexOf("event: reasoning");
        int firstDelta = body.indexOf("event: delta");
        int usage = body.indexOf("event: usage");
        int done = body.indexOf("event: done");

        assertThat(start).isZero();
        assertThat(reasoning).isGreaterThan(start);
        assertThat(firstDelta).isGreaterThan(reasoning);
        assertThat(usage).isGreaterThan(firstDelta);
        assertThat(done).isGreaterThan(usage);
        assertThat(body).contains("\"finishReason\":\"stop\"");
        assertThat(body).contains("\"promptTokens\":30").contains("\"completionTokens\":12");
        assertThat(body).doesNotContain("event: error");
    }

    @Test
    void persistsUserAndAssistantMessagesAndCallLog() throws Exception {
        String code = "chat-" + UUID.randomUUID().toString().substring(0, 8);
        long providerId = createProvider(code, API_KEY);
        String requestId = "req-" + UUID.randomUUID();

        performStreaming(body(requestId, null, providerId, true));

        Long sessionId = jdbc.queryForObject(
                "SELECT id FROM chat_session ORDER BY id DESC LIMIT 1", Long.class);
        List<java.util.Map<String, Object>> messages = jdbc.queryForList(
                "SELECT role, status, content FROM chat_message WHERE session_id = ? ORDER BY seq", sessionId);

        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).get("role")).isEqualTo("user");
        assertThat(messages.get(0).get("status")).isEqualTo("COMPLETED");
        assertThat(messages.get(1).get("role")).isEqualTo("assistant");
        assertThat(messages.get(1).get("status")).isEqualTo("COMPLETED");
        assertThat(String.valueOf(messages.get(1).get("content"))).isEqualTo("JVM 内存模型");

        java.util.Map<String, Object> log = jdbc.queryForMap(
                "SELECT * FROM ai_call_log WHERE request_id = ?", requestId);
        assertThat(log.get("status")).isEqualTo("SUCCESS");
        assertThat(log.get("usage_estimated")).isEqualTo(0);
        assertThat(log.get("prompt_tokens")).isEqualTo(30);
    }

    @Test
    void autoCreatesSessionWithQuestionPrefixTitle() throws Exception {
        long providerId = createProvider("chat-" + UUID.randomUUID().toString().substring(0, 8), API_KEY);

        performStreaming(body("req-" + UUID.randomUUID(), null, providerId, true));

        String title = jdbc.queryForObject(
                "SELECT title FROM chat_session ORDER BY id DESC LIMIT 1", String.class);
        assertThat(title).isEqualTo("请解释 JVM 内存模型");
    }

    @Test
    void reusesExistingSession() throws Exception {
        long providerId = createProvider("chat-" + UUID.randomUUID().toString().substring(0, 8), API_KEY);
        var session = sessionService.create(new com.interviewcopilot.chat.dto.SessionCreateRequest(
                "已有会话", "QA", null, "chat-model", null));

        performStreaming(body("req-" + UUID.randomUUID(), session.id(), providerId, true));

        Integer count = jdbc.queryForObject(
                "SELECT message_count FROM chat_session WHERE id = ?", Integer.class, session.id());
        assertThat(count).isEqualTo(2);
    }

    // ---- 取消 ----

    @Test
    void cancelEmitsDoneCancelledAndKeepsPartialContent() throws Exception {
        long providerId = createProvider("chat-" + UUID.randomUUID().toString().substring(0, 8), API_KEY);
        mode = "slow";
        String requestId = "req-" + UUID.randomUUID();

        // 流是阻塞写，必须在独立线程发起，主线程才能执行取消
        java.util.concurrent.atomic.AtomicReference<String> captured = new java.util.concurrent.atomic.AtomicReference<>();
        Thread streaming = new Thread(() -> {
            try {
                captured.set(mockMvc.perform(post("/chat/completions")
                                .header("X-ICP-Token", TOKEN)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body(requestId, null, providerId, true)))
                        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
            } catch (Exception error) {
                captured.set("ERROR:" + error.getMessage());
            }
        });
        streaming.setDaemon(true);
        streaming.start();

        Thread.sleep(500);
        mockMvc.perform(post("/chat/requests/" + requestId + "/cancel").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelled").value(true));

        streaming.join(15_000);
        String response = captured.get();

        assertThat(response).contains("\"finishReason\":\"cancelled\"");

        java.util.Map<String, Object> assistant = jdbc.queryForMap(
                "SELECT status, content FROM chat_message WHERE session_id = "
                        + "(SELECT id FROM chat_session ORDER BY id DESC LIMIT 1) AND role = 'assistant'");
        assertThat(assistant.get("status")).isEqualTo("CANCELLED");
        assertThat(String.valueOf(assistant.get("content"))).isNotEmpty();
    }

    @Test
    void cancelUnknownRequestReturns404() throws Exception {
        mockMvc.perform(post("/chat/requests/never-existed/cancel").header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"));
    }

    // ---- 错误 ----

    @Test
    void upstreamAuthFailureEmitsErrorWithoutDone() throws Exception {
        long providerId = createProvider("chat-" + UUID.randomUUID().toString().substring(0, 8), API_KEY);
        mode = "auth";

        MvcResult result = performStreaming(body("req-" + UUID.randomUUID(), null, providerId, true));
        String response = result.getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(response).contains("event: error");
        assertThat(response).contains("AI_PROVIDER_AUTH_FAILED");
        assertThat(response).doesNotContain("event: done");

        java.util.Map<String, Object> assistant = jdbc.queryForMap(
                "SELECT status, error_code FROM chat_message WHERE session_id = "
                        + "(SELECT id FROM chat_session ORDER BY id DESC LIMIT 1) AND role = 'assistant'");
        assertThat(assistant.get("status")).isEqualTo("FAILED");
        assertThat(assistant.get("error_code")).isEqualTo("AI_PROVIDER_AUTH_FAILED");
    }

    @Test
    void duplicateInFlightRequestIdReturnsConflict() throws Exception {
        long providerId = createProvider("chat-" + UUID.randomUUID().toString().substring(0, 8), API_KEY);
        String requestId = "req-" + UUID.randomUUID();

        // 模拟"该 requestId 仍有进行中的流"：直接占位注册表
        assertThat(tokenRegistry.tryRegister(requestId)).isNotNull();

        mockMvc.perform(post("/chat/completions").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(requestId, null, providerId, true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("COMMON_CONFLICT"));

        tokenRegistry.complete(requestId);
    }

    @Test
    void disabledProviderReturns409() throws Exception {
        String code = "chat-" + UUID.randomUUID().toString().substring(0, 8);
        long providerId = createProvider(code, API_KEY);
        jdbc.update("UPDATE ai_provider SET enabled = 0 WHERE id = ?", providerId);

        mockMvc.perform(post("/chat/completions").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("req-" + UUID.randomUUID(), null, providerId, true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("AI_PROVIDER_DISABLED"));
    }

    @Test
    void missingCredentialReturns409() throws Exception {
        String code = "chat-nokey-" + UUID.randomUUID().toString().substring(0, 6);
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                code, "无 Key", "OPENAI_COMPATIBLE", baseUrl, null, null, true, 0));
        providers.add(provider);
        jdbc.update("""
                INSERT INTO ai_model (provider_id, model_key, display_name, context_window,
                                      max_output_tokens, supports_stream, supports_reasoning,
                                      default_temperature, is_default, enabled, sort_order)
                VALUES (?, 'chat-model', 'Chat Model', 8192, 2048, 1, 0, 0.7, 1, 1, 0)
                """, provider.id());
        credentials.block(code);

        mockMvc.perform(post("/chat/completions").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("req-" + UUID.randomUUID(), null, provider.id(), true)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFIG_KEY_UNAVAILABLE"));
    }

    @Test
    void missingQuestionRejectedByValidation() throws Exception {
        mockMvc.perform(post("/chat/completions").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"requestId\":\"r1\",\"providerId\":1,\"modelKey\":\"m\"}"))
                .andExpect(status().isBadRequest());
    }

    /**
     * D-122 回归：SSE 客户端（{@code Accept: text/event-stream}）在 preflight 失败时
     * 必须拿到 **JSON 错误信封 + 正确状态码**，而不是容器级 500 + 空响应体。
     *
     * <p>原缺陷：异常交给 {@code @ExceptionHandler} 返回 application/json，而请求只接受
     * text/event-stream，内容协商失败（HttpMediaTypeNotAcceptable），最终退化成 500，
     * 前端只能显示 "COMMON_INTERNAL_ERROR / 请求失败（HTTP 500）"，用户看不到真实原因。
     */
    @Test
    void sseClientReceivesJsonErrorEnvelopeWhenKeyMissing() throws Exception {
        long providerId = createProvider("chat-sse-" + UUID.randomUUID().toString().substring(0, 8), null);

        mockMvc.perform(post("/chat/completions").header("X-ICP-Token", TOKEN)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("req-" + UUID.randomUUID(), null, providerId, true)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("CONFIG_KEY_UNAVAILABLE"))
                .andExpect(jsonPath("$.error.message").value("该供应商尚未配置 API Key"));
    }

    // ---- 非流式 ----

    @Test
    void nonStreamReturnsJsonMessage() throws Exception {
        long providerId = createProvider("chat-" + UUID.randomUUID().toString().substring(0, 8), API_KEY);

        mockMvc.perform(post("/chat/completions").header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("req-" + UUID.randomUUID(), null, providerId, false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.message.role").value("assistant"))
                .andExpect(jsonPath("$.data.message.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.message.content").value("JVM 内存模型"));
    }

    @Test
    void completionsRequireToken() throws Exception {
        mockMvc.perform(post("/chat/completions").contentType(MediaType.APPLICATION_JSON)
                        .content(body("r", null, 1L, true)))
                .andExpect(status().isUnauthorized());
    }
}
