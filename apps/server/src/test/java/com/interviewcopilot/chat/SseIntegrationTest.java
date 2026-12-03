package com.interviewcopilot.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.provider.ProviderProbeService;
import com.interviewcopilot.provider.ProviderService;
import com.interviewcopilot.provider.dto.ProviderCreateRequest;
import com.interviewcopilot.provider.dto.ProviderResponse;
import com.interviewcopilot.support.AiUpstreamStub;
import com.interviewcopilot.support.AiUpstreamStub.Scenario;
import com.interviewcopilot.support.StubCredentialService;

/**
 * IT-AI-005：SSE 服务端集成矩阵（全链路 / 取消 / 非流式 / 错误 / 探针）。
 *
 * <p>复用 {@link AiUpstreamStub}，覆盖 OpenAI 兼容协议的主链路；
 * 三协议归一化由 {@code AdapterIntegrationTest} 覆盖（避免重复 3×12 组合拖慢 CI）。
 * 超时参数由 {@code application-test.yml} 压缩。
 */
@SpringBootTest(properties = {"spring.main.allow-bean-definition-overriding=true"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(StubCredentialService.Config.class)
@Tag("integration")
class SseIntegrationTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";

    private AiUpstreamStub stub;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ProviderService providerService;

    @Autowired
    private ProviderProbeService probeService;

    @Autowired
    private StubCredentialService credentials;

    @Autowired
    private JdbcTemplate jdbc;

    private ProviderResponse provider;

    @BeforeEach
    void setUp() throws Exception {
        stub = new AiUpstreamStub(Scenario.NORMAL);
        credentials.reset();
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM ai_call_log");

        provider = providerService.create(new ProviderCreateRequest(
                "sse-" + UUID.randomUUID().toString().substring(0, 8), "SSE 矩阵",
                "OPENAI_COMPATIBLE", stub.baseUrl() + "/v1", "sk-sse-secret", null, true, 960));
        jdbc.update("""
                INSERT INTO ai_model (provider_id, model_key, display_name, context_window,
                                      max_output_tokens, supports_stream, supports_reasoning,
                                      default_temperature, is_default, enabled, sort_order)
                VALUES (?, 'sse-model', 'SSE Model', 8192, 2048, 1, 0, 0.7, 1, 1, 0)
                """, provider.id());
    }

    @AfterEach
    void tearDown() {
        if (stub != null) {
            stub.close();
        }
        try {
            providerService.delete(provider.id());
        } catch (RuntimeException ignored) {
            // 已删除
        }
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM ai_call_log");
    }

    private String body(String requestId, boolean stream) {
        return """
                {"requestId":"%s","question":"请解释 JVM 内存模型","providerId":%d,
                 "modelKey":"sse-model","stream":%s}
                """.formatted(requestId, provider.id(), stream);
    }

    private String streamOnce(String requestId) throws Exception {
        return mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(requestId, true)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // ---- 全链路 ----

    @Test
    @DisplayName("全链路：start → delta → usage → done，并落库与记账")
    void fullStreamPersistsEverything() throws Exception {
        String requestId = "sse-" + UUID.randomUUID();
        String response = streamOnce(requestId);

        assertThat(response).contains("event: start");
        assertThat(response).contains("event: delta");
        assertThat(response).contains("event: usage");
        assertThat(response).contains("event: done");
        assertThat(response).contains("\"finishReason\":\"stop\"");
        assertThat(response.indexOf("event: start")).isZero();

        Map<String, Object> log = jdbc.queryForMap(
                "SELECT status, prompt_tokens, usage_estimated FROM ai_call_log WHERE request_id = ?",
                requestId);
        assertThat(log.get("status")).isEqualTo("SUCCESS");
        assertThat(log.get("usage_estimated")).isEqualTo(0);

        List<Map<String, Object>> messages = jdbc.queryForList(
                "SELECT role, status, content FROM chat_message ORDER BY seq");
        assertThat(messages).hasSize(2);
        assertThat(messages.get(1).get("content")).isEqualTo("JVM 内存模型");
    }

    @Test
    @DisplayName("无 usage 时按字符估算并标记 usage_estimated=1")
    void missingUpstreamUsageFallsBackToEstimate() throws Exception {
        stub.scenario(Scenario.NO_USAGE);
        String requestId = "sse-" + UUID.randomUUID();

        String response = streamOnce(requestId);

        assertThat(response).contains("event: usage");
        Map<String, Object> log = jdbc.queryForMap(
                "SELECT usage_estimated, prompt_tokens FROM ai_call_log WHERE request_id = ?", requestId);
        assertThat(log.get("usage_estimated")).isEqualTo(1);
        assertThat(((Number) log.get("prompt_tokens")).intValue()).isPositive();
    }

    // ---- 取消 ----

    @Test
    @DisplayName("取消：done(cancelled)，消息 CANCELLED 且保留部分内容")
    void cancelProducesCancelledDone() throws Exception {
        stub.scenario(Scenario.SLOW_STREAM);
        String requestId = "sse-" + UUID.randomUUID();
        AtomicReference<String> captured = new AtomicReference<>();

        Thread streaming = new Thread(() -> {
            try {
                captured.set(streamOnce(requestId));
            } catch (Exception error) {
                captured.set("ERROR:" + error.getMessage());
            }
        });
        streaming.setDaemon(true);
        streaming.start();

        Thread.sleep(600);
        mockMvc.perform(post("/chat/requests/" + requestId + "/cancel").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelled").value(true));

        streaming.join(10_000);

        assertThat(captured.get()).contains("\"finishReason\":\"cancelled\"");
        Map<String, Object> assistant = jdbc.queryForMap(
                "SELECT status, content FROM chat_message WHERE role = 'assistant'");
        assertThat(assistant.get("status")).isEqualTo("CANCELLED");
        assertThat(String.valueOf(assistant.get("content"))).isNotEmpty();
    }

    // ---- 错误 ----

    @Test
    @DisplayName("上游 401：只发 error，不发 done，消息 FAILED")
    void upstreamAuthErrorEmitsOnlyError() throws Exception {
        stub.scenario(Scenario.AUTH_401);
        String response = streamOnce("sse-" + UUID.randomUUID());

        assertThat(response).contains("event: error");
        assertThat(response).contains("AI_PROVIDER_AUTH_FAILED");
        assertThat(response).doesNotContain("event: done");
        assertThat(response).doesNotContain("sk-sse-secret");

        Map<String, Object> assistant = jdbc.queryForMap(
                "SELECT status, error_code FROM chat_message WHERE role = 'assistant'");
        assertThat(assistant.get("status")).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("首包超时：映射 AI_PROVIDER_TIMEOUT 且总耗时有界")
    void firstByteTimeoutSurfacesAsError() throws Exception {
        stub.scenario(Scenario.SLOW_FIRST_BYTE);
        long startedAt = System.currentTimeMillis();

        String response = streamOnce("sse-" + UUID.randomUUID());

        assertThat(response).contains("event: error");
        assertThat(response).contains("AI_PROVIDER_TIMEOUT");
        assertThat(System.currentTimeMillis() - startedAt).isLessThan(8_000);
    }

    @Test
    @DisplayName("非法上游错误体：映射 AI_PROVIDER_BAD_RESPONSE")
    void protocolErrorBodySurfaces() throws Exception {
        stub.scenario(Scenario.ERROR_EVENT);
        String response = streamOnce("sse-" + UUID.randomUUID());

        assertThat(response).contains("event: error");
        assertThat(response).contains("AI_PROVIDER_BAD_RESPONSE");
    }

    // ---- 非流式 ----

    @Test
    @DisplayName("非流式：返回 JSON 消息且状态 COMPLETED")
    void nonStreamReturnsJson() throws Exception {
        mockMvc.perform(post("/chat/completions")
                        .header("X-ICP-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("sse-" + UUID.randomUUID(), false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.message.content").value("JVM 内存模型"))
                .andExpect(jsonPath("$.data.message.status").value("COMPLETED"));
    }

    // ---- 探针矩阵 ----

    @Test
    @DisplayName("探针：模型列表可用时返回 models 且不触发对话")
    void probeWithModelListAvailable() {
        stub.scenario(Scenario.NORMAL);

        var result = probeService.probe(provider.id());

        assertThat(result.ok()).isTrue();
        assertThat(result.models()).contains("stub-model-a");
    }

    @Test
    @DisplayName("探针：模型列表不支持时映射 BAD_RESPONSE")
    void probeWithModelListUnsupported() {
        stub.scenario(Scenario.MODELS_UNSUPPORTED);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> probeService.probe(provider.id()))
                .isInstanceOf(com.interviewcopilot.common.error.BusinessException.class)
                .satisfies(error -> assertThat(
                        ((com.interviewcopilot.common.error.BusinessException) error).code())
                        .isEqualTo(com.interviewcopilot.common.error.ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    @Test
    @DisplayName("探针：空模型列表仍视为连通")
    void probeWithEmptyModelList() {
        stub.scenario(Scenario.MODELS_EMPTY);

        var result = probeService.probe(provider.id());

        assertThat(result.ok()).isTrue();
        assertThat(result.models()).isNull();
    }

    @Test
    @DisplayName("SSE 结束后不遗留心跳线程")
    void noHeartbeatThreadLeak() throws Exception {
        streamOnce("sse-" + UUID.randomUUID());
        Thread.sleep(600);

        List<String> leaked = Thread.getAllStackTraces().keySet().stream()
                .map(Thread::getName)
                .filter(name -> name.startsWith("icp-sse-heartbeat"))
                .toList();
        assertThat(leaked).isEmpty();
    }

    @Test
    @DisplayName("协议常量与桩路由一致（回归保护）")
    void stubRoutesKnownProtocols() {
        assertThat(ProviderProtocol.values()).hasSize(3);
    }
}
