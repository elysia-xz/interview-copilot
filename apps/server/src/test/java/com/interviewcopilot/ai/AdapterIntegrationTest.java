package com.interviewcopilot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.AnthropicAdapter;
import com.interviewcopilot.ai.adapter.GeminiAdapter;
import com.interviewcopilot.ai.adapter.OpenAiCompatibleAdapter;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.config.AppProperties;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.support.AiUpstreamStub;
import com.interviewcopilot.support.AiUpstreamStub.Scenario;

/**
 * IT-AI-004：三协议适配器集成矩阵（正常 / 推理 / 无 usage / 错误 / 超时 / 取消）。
 *
 * <p>**测试性质说明**：全部基于本地 {@link AiUpstreamStub} 桩，
 * 验证的是"协议解析与归一化"，**不代表真实供应商 API 验证**。
 */
@Tag("integration")
class AdapterIntegrationTest {

    private AiUpstreamStub stub;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws Exception {
        stub = new AiUpstreamStub();
    }

    @AfterEach
    void tearDown() {
        if (stub != null) {
            stub.close();
        }
    }

    private static TimeoutPolicy timeouts() {
        AppProperties properties = new AppProperties();
        properties.getAi().setConnectTimeoutMs(1_000);
        properties.getAi().setFirstByteTimeoutMs(1_500);
        properties.getAi().setIdleTimeoutMs(1_500);
        properties.getAi().setTotalTimeoutMs(4_000);
        return new TimeoutPolicy(properties);
    }

    private AiProtocolAdapter adapter(ProviderProtocol protocol) {
        TimeoutPolicy policy = timeouts();
        return switch (protocol) {
            case OPENAI_COMPATIBLE -> new OpenAiCompatibleAdapter(mapper, policy);
            case ANTHROPIC -> new AnthropicAdapter(mapper, policy);
            case GEMINI -> new GeminiAdapter(mapper, policy);
        };
    }

    private ProviderRuntimeConfig config(ProviderProtocol protocol) {
        String base = stub.baseUrl();
        return switch (protocol) {
            case OPENAI_COMPATIBLE -> new ProviderRuntimeConfig(
                    1L, "openai", protocol, base + "/v1", "sk-stub-key", "stub-model-a",
                    Map.of(), 0.7, 512);
            case ANTHROPIC -> new ProviderRuntimeConfig(
                    2L, "anthropic", protocol, base, "sk-ant-stub", "stub-claude",
                    Map.of(), 0.7, 512);
            case GEMINI -> new ProviderRuntimeConfig(
                    3L, "gemini", protocol, base + "/v1beta", "AIza-stub", "models/stub-gemini",
                    Map.of(), 0.7, 512);
        };
    }

    private List<AiStreamEvent> collect(ProviderProtocol protocol) {
        List<AiStreamEvent> events = new ArrayList<>();
        adapter(protocol).streamChat(config(protocol),
                AiChatRequest.singleUser("请解释 JVM 内存模型", 0.7, 512),
                events::add, new CancellationToken("it-" + protocol));
        return events;
    }

    private static String textOf(List<AiStreamEvent> events) {
        return events.stream()
                .filter(e -> e instanceof AiStreamEvent.TextDelta)
                .map(e -> ((AiStreamEvent.TextDelta) e).content())
                .reduce("", String::concat);
    }

    // ---- 正常流（三协议） ----

    @ParameterizedTest(name = "{0} 正常流")
    @EnumSource(ProviderProtocol.class)
    @DisplayName("三协议正常流：文本拼接 / usage / Completed 一致")
    void normalStreamIsNormalizedIdentically(ProviderProtocol protocol) {
        stub.scenario(Scenario.NORMAL);
        List<AiStreamEvent> events = collect(protocol);

        assertThat(textOf(events)).as("文本拼接").isEqualTo("JVM 内存模型");
        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).hasSize(1);
        AiStreamEvent.Usage usage = (AiStreamEvent.Usage) events.stream()
                .filter(e -> e instanceof AiStreamEvent.Usage).findFirst().orElseThrow();
        // 各协议 prompt token 口径不同（OpenAI/Gemini 20、Anthropic 25），只断言为正
        assertThat(usage.promptTokens()).isPositive();
        assertThat(usage.completionTokens()).as(protocol + " 完成 token").isIn(8, 9);
        assertThat(usage.estimated()).isFalse();
        assertThat(events.get(events.size() - 1)).isInstanceOf(AiStreamEvent.Completed.class);
    }

    // ---- 推理片段（OpenAI / Anthropic） ----

    @ParameterizedTest(name = "{0} 推理片段")
    @EnumSource(value = ProviderProtocol.class,
            names = {"OPENAI_COMPATIBLE", "ANTHROPIC"})
    @DisplayName("推理片段映射为 ReasoningDelta，不与正文混淆")
    void reasoningIsSeparatedFromContent(ProviderProtocol protocol) {
        stub.scenario(Scenario.REASONING);
        List<AiStreamEvent> events = collect(protocol);

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.ReasoningDelta).hasSize(1);
        assertThat(textOf(events)).isEqualTo("JVM 内存模型");
    }

    // ---- 无 usage ----

    @ParameterizedTest(name = "{0} 无 usage")
    @EnumSource(ProviderProtocol.class)
    @DisplayName("上游不返回 usage 时不应伪造 Usage 事件")
    void missingUsageProducesNoUsageEvent(ProviderProtocol protocol) {
        stub.scenario(Scenario.NO_USAGE);
        List<AiStreamEvent> events = collect(protocol);

        assertThat(events).filteredOn(e -> e instanceof AiStreamEvent.Usage).isEmpty();
        assertThat(textOf(events)).isEqualTo("JVM 内存模型");
    }

    // ---- 错误矩阵 ----

    @ParameterizedTest(name = "{0} 401 → AUTH_FAILED")
    @EnumSource(ProviderProtocol.class)
    void unauthorizedMapsToAuthFailed(ProviderProtocol protocol) {
        stub.scenario(Scenario.AUTH_401);

        assertThatThrownBy(() -> collect(protocol))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED);
                    assertThat(ex.retryable()).isFalse();
                    assertThat(ex.getMessage()).doesNotContain("sk-stub-key").doesNotContain("AIza-stub");
                });
    }

    @ParameterizedTest(name = "{0} 429 → RATE_LIMITED")
    @EnumSource(ProviderProtocol.class)
    void rateLimitIsRetryableWithRetryAfter(ProviderProtocol protocol) {
        stub.scenario(Scenario.RATE_429);

        assertThatThrownBy(() -> collect(protocol))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
                    assertThat(ex.retryable()).isTrue();
                    assertThat(ex.retryAfterMs()).isEqualTo(1_000L);
                });
    }

    @ParameterizedTest(name = "{0} 500 → CONNECT_FAILED")
    @EnumSource(ProviderProtocol.class)
    void serverErrorIsRetryable(ProviderProtocol protocol) {
        stub.scenario(Scenario.SERVER_500);

        assertThatThrownBy(() -> collect(protocol))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> {
                    AiProviderException ex = (AiProviderException) error;
                    assertThat(ex.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_CONNECT_FAILED);
                    assertThat(ex.retryable()).isTrue();
                });
    }

    @ParameterizedTest(name = "{0} 协议级错误体 → BAD_RESPONSE")
    @EnumSource(ProviderProtocol.class)
    void protocolErrorBodyMapsToBadResponse(ProviderProtocol protocol) {
        stub.scenario(Scenario.ERROR_EVENT);

        assertThatThrownBy(() -> collect(protocol))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    // ---- 超时矩阵 ----

    @ParameterizedTest(name = "{0} 首包超时")
    @EnumSource(ProviderProtocol.class)
    @DisplayName("首包超时在压缩配置下 ≤4 s 内映射 TIMEOUT")
    void firstByteTimeoutMapsToTimeout(ProviderProtocol protocol) {
        stub.scenario(Scenario.SLOW_FIRST_BYTE);
        long startedAt = System.currentTimeMillis();

        assertThatThrownBy(() -> collect(protocol))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_TIMEOUT));

        assertThat(System.currentTimeMillis() - startedAt).as("不应挂起".concat(""))
                .isLessThan(4_500);
    }

    @ParameterizedTest(name = "{0} 空闲超时")
    @EnumSource(ProviderProtocol.class)
    @DisplayName("流空闲超时在压缩配置下映射 TIMEOUT")
    void idleTimeoutMapsToTimeout(ProviderProtocol protocol) {
        stub.scenario(Scenario.SLOW_STREAM);
        long startedAt = System.currentTimeMillis();

        assertThatThrownBy(() -> collect(protocol))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_TIMEOUT));

        assertThat(System.currentTimeMillis() - startedAt).isLessThan(4_500);
    }

    // ---- 取消矩阵 ----

    @ParameterizedTest(name = "{0} 取消")
    @EnumSource(ProviderProtocol.class)
    @DisplayName("取消后立即返回且不产生 Completed")
    void cancellationStopsConsumption(ProviderProtocol protocol) {
        stub.scenario(Scenario.SLOW_STREAM);
        CancellationToken token = new CancellationToken("cancel-" + protocol);
        List<AiStreamEvent> events = new ArrayList<>();
        long startedAt = System.currentTimeMillis();

        Thread canceller = new Thread(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            token.cancel();
        });
        canceller.setDaemon(true);
        canceller.start();

        adapter(protocol).streamChat(config(protocol),
                AiChatRequest.singleUser("q", null, null), events::add, token);

        assertThat(System.currentTimeMillis() - startedAt).isLessThan(3_000);
        assertThat(token.isCancelled()).isTrue();
        assertThat(events).noneMatch(e -> e instanceof AiStreamEvent.Completed);
    }

    // ---- 模型列表探针 ----

    @ParameterizedTest(name = "{0} 模型列表")
    @EnumSource(ProviderProtocol.class)
    void listModelsReturnsRemoteKeys(ProviderProtocol protocol) {
        stub.scenario(Scenario.NORMAL);

        var models = adapter(protocol).listModels(config(protocol));

        assertThat(models).isNotEmpty();
        assertThat(models.get(0).modelKey()).doesNotStartWith("models/");
    }

    @ParameterizedTest(name = "{0} 模型列表不支持")
    @EnumSource(ProviderProtocol.class)
    void unsupportedModelListMapsToBadResponse(ProviderProtocol protocol) {
        stub.scenario(Scenario.MODELS_UNSUPPORTED);

        assertThatThrownBy(() -> adapter(protocol).listModels(config(protocol)))
                .isInstanceOf(AiProviderException.class)
                .satisfies(error -> assertThat(((AiProviderException) error).errorCode())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    @Test
    @DisplayName("探针只请求模型列表，不发起对话请求")
    void probeDoesNotCallChatEndpoint() {
        stub.scenario(Scenario.NORMAL);

        var result = adapter(ProviderProtocol.OPENAI_COMPATIBLE).testConnection(config(ProviderProtocol.OPENAI_COMPATIBLE));

        assertThat(result.ok()).isTrue();
        assertThat(stub.hits("/chat/completions")).as("探针不应产生对话费用").isZero();
        assertThat(stub.hits("/models")).isEqualTo(1);
    }

    @Test
    @DisplayName("三协议在正常流结束后不遗留适配器线程")
    void noWatchdogThreadsLeak() throws Exception {
        for (ProviderProtocol protocol : ProviderProtocol.values()) {
            stub.scenario(Scenario.NORMAL);
            collect(protocol);
        }
        Thread.sleep(600);

        List<String> leaked = Thread.getAllStackTraces().keySet().stream()
                .map(Thread::getName)
                .filter(name -> name.startsWith("icp-") && name.contains("watchdog"))
                .toList();
        assertThat(leaked).as("不应残留看门狗线程").isEmpty();
    }
}
