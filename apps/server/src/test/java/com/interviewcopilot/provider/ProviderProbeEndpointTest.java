package com.interviewcopilot.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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
import org.springframework.test.web.servlet.MockMvc;

import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.security.credential.CredentialSaveOptions;
import com.interviewcopilot.security.credential.CredentialService;
import com.interviewcopilot.support.StubCredentialService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * IT-AI-002：三协议桩上游下 {@code POST /providers/{id}/test} 的端点级验证。
 *
 * <p>桩按 URL 前缀模拟不同行为（成功/401/429/500/慢响应/不支持模型列表/空列表），
 * 并统计"是否发起过对话补全请求"以断言探针**不产生对话费用**。
 *
 * <p>**为什么 Mock 掉 {@link CredentialService}**：本类验证的是"探测编排 + 三协议错误映射"，
 * 不是凭据存储。使用真实 Windows CredMan 会与 `CredentialOrphanCleaner`（删除库中不存在的
 * 供应商凭据）产生跨测试类干扰，导致偶发 {@code CONFIG_KEY_UNAVAILABLE}。
 * 凭据真实读写已由 TASK-015/016 的专项测试覆盖。
 */
@SpringBootTest(properties = {
        "app.ai.connect-timeout-ms=800",
        "app.ai.first-byte-timeout-ms=1200",
        "app.ai.idle-timeout-ms=1200",
        "app.ai.total-timeout-ms=2000",
        "app.ai.probe-timeout-ms=1500",
        "spring.main.allow-bean-definition-overriding=true"
})
@AutoConfigureMockMvc
@Import(StubCredentialService.Config.class)
@EnabledOnOs(OS.WINDOWS)
class ProviderProbeEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final String API_KEY = "sk-probe-secret-1234";

    private static HttpServer stub;
    private static String baseUrl;
    private static final AtomicInteger chatCalls = new AtomicInteger();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProviderService providerService;

    @Autowired
    private StubCredentialService credentialService;

    private final List<ProviderResponse> created = new ArrayList<>();

    @BeforeAll
    static void startStub() throws IOException {
        stub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stub.createContext("/", ProviderProbeEndpointTest::handle);
        // HttpServer 默认单线程串行处理：慢响应会阻塞后续用例，必须用线程池
        stub.setExecutor(Executors.newFixedThreadPool(8));
        stub.start();
        baseUrl = "http://127.0.0.1:" + stub.getAddress().getPort();
    }

    @AfterAll
    static void stopStub() {
        if (stub != null) {
            stub.stop(0);
        }
    }

    @BeforeEach
    void resetCredentials() {
        credentialService.reset();
    }

    private static void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        // 对话补全类路径（探针不应命中）
        if (path.contains("/chat/completions") || path.endsWith("/messages")
                || path.contains(":streamGenerateContent")) {
            chatCalls.incrementAndGet();
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
            return;
        }

        if (path.contains("auth-")) {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
            return;
        }
        if (path.contains("rate-")) {
            exchange.getResponseHeaders().add("Retry-After", "1");
            exchange.sendResponseHeaders(429, -1);
            exchange.close();
            return;
        }
        if (path.contains("err-")) {
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
            return;
        }
        if (path.contains("slow-")) {
            try {
                Thread.sleep(4_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
            return;
        }
        if (path.contains("nomodels-")) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        if (path.contains("empty-")) {
            respondJson(exchange, path.contains("gemini") ? "{\"models\":[]}" : "{\"data\":[]}");
            return;
        }
        respondJson(exchange, path.contains("gemini")
                ? "{\"models\":[{\"name\":\"models/gemini-2.5-pro\"},{\"name\":\"models/gemini-2.5-flash\"}]}"
                : "{\"data\":[{\"id\":\"model-a\"},{\"id\":\"model-b\"}]}");
    }

    private static void respondJson(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @AfterEach
    void tearDown() {
        for (ProviderResponse provider : created) {
            try {
                providerService.delete(provider.id());
            } catch (RuntimeException ignored) {
                // 已删除或不存在
            }
        }
        created.clear();
    }

    private long createProvider(String protocol, String pathPrefix) {
        return createProvider(protocol, pathPrefix, API_KEY);
    }

    private long createProvider(String protocol, String pathPrefix, String apiKey) {
        String code = "probe-" + UUID.randomUUID().toString().substring(0, 8);
        String providerBaseUrl = switch (protocol) {
            case "OPENAI_COMPATIBLE" -> baseUrl + "/" + pathPrefix + "-openai";
            case "ANTHROPIC" -> baseUrl + "/" + pathPrefix + "-anthropic";
            default -> baseUrl + "/" + pathPrefix + "-gemini";
        };
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                code, "探针 " + protocol, protocol, providerBaseUrl, apiKey, null, true, 900));
        created.add(provider);
        return provider.id();
    }

    private void expectCode(long id, int httpStatus, String code) throws Exception {
        var response = mockMvc.perform(post("/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                .andReturn().getResponse();
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(response.getStatus())
                .as("unexpected status, body=" + body)
                .isEqualTo(httpStatus);
        assertThat(body).contains(code);
    }

    // ---- 三协议成功 ----

    @Test
    void openAiCompatibleProbeSucceedsWithModels() throws Exception {
        long id = createProvider("OPENAI_COMPATIBLE", "ok");

        mockMvc.perform(post("/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.latencyMs").isNumber())
                .andExpect(jsonPath("$.data.models[0]").value("model-a"));
    }

    @Test
    void anthropicProbeSucceedsWithModels() throws Exception {
        long id = createProvider("ANTHROPIC", "ok");

        mockMvc.perform(post("/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.models[1]").value("model-b"));
    }

    @Test
    void geminiProbeStripsModelsPrefix() throws Exception {
        long id = createProvider("GEMINI", "ok");

        mockMvc.perform(post("/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true))
                .andExpect(jsonPath("$.data.models[0]").value("gemini-2.5-pro"));
    }

    @Test
    void probeNeverCallsChatCompletion() throws Exception {
        chatCalls.set(0);
        long openai = createProvider("OPENAI_COMPATIBLE", "ok");
        long anthropic = createProvider("ANTHROPIC", "ok");
        long gemini = createProvider("GEMINI", "ok");

        for (long id : new long[] { openai, anthropic, gemini }) {
            mockMvc.perform(post("/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                    .andExpect(status().isOk());
        }
        assertThat(chatCalls.get()).as("探针不应发起对话补全请求").isZero();
    }

    // ---- 错误分支 ----

    @Test
    void authFailureMapsToAuthFailedForAllProtocols() throws Exception {
        for (String protocol : new String[] { "OPENAI_COMPATIBLE", "ANTHROPIC", "GEMINI" }) {
            long id = createProvider(protocol, "auth");
            expectCode(id, 502, "AI_PROVIDER_AUTH_FAILED");
        }
    }

    @Test
    void rateLimitMapsToRateLimited() throws Exception {
        long id = createProvider("OPENAI_COMPATIBLE", "rate");
        expectCode(id, 429, "AI_PROVIDER_RATE_LIMITED");
    }

    @Test
    void serverErrorMapsToConnectFailed() throws Exception {
        long id = createProvider("ANTHROPIC", "err");
        expectCode(id, 502, "AI_PROVIDER_CONNECT_FAILED");
    }

    @Test
    void unsupportedModelListMapsToBadResponse() throws Exception {
        long id = createProvider("GEMINI", "nomodels");
        expectCode(id, 502, "AI_PROVIDER_BAD_RESPONSE");
    }

    @Test
    void slowUpstreamTimesOutWithinProbeTimeout() throws Exception {
        long id = createProvider("OPENAI_COMPATIBLE", "slow");
        long startedAt = System.currentTimeMillis();

        expectCode(id, 504, "AI_PROVIDER_TIMEOUT");

        long elapsed = System.currentTimeMillis() - startedAt;
        assertThat(elapsed).as("探针超时不应挂起数分钟").isLessThan(5_000);
    }

    @Test
    void missingCredentialMapsToKeyUnavailable() throws Exception {
        String code = "probe-nokey-" + UUID.randomUUID().toString().substring(0, 6);
        ProviderResponse provider = providerService.create(new ProviderCreateRequest(
                code, "无 Key", "OPENAI_COMPATIBLE", baseUrl + "/ok-openai", null, null, true, 0));
        created.add(provider);
        // 模拟"凭据已被删除/未配置"
        credentialService.block(code);

        mockMvc.perform(post("/providers/" + provider.id() + "/test").header("X-ICP-Token", TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CONFIG_KEY_UNAVAILABLE"));
    }

    @Test
    void unknownProviderReturnsNotFound() throws Exception {
        expectCode(999_999L, 404, "AI_PROVIDER_NOT_FOUND");
    }

    @Test
    void emptyModelListStillSucceeds() throws Exception {
        long id = createProvider("OPENAI_COMPATIBLE", "empty");

        mockMvc.perform(post("/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ok").value(true));
    }

    @Test
    void probeRequiresToken() throws Exception {
        long id = createProvider("OPENAI_COMPATIBLE", "ok");

        mockMvc.perform(post("/providers/" + id + "/test"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
    }

    @Test
    void responseNeverContainsApiKey() throws Exception {
        long id = createProvider("OPENAI_COMPATIBLE", "ok");

        String body = mockMvc.perform(post("/providers/" + id + "/test").header("X-ICP-Token", TOKEN))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).doesNotContain(API_KEY);
    }
}
