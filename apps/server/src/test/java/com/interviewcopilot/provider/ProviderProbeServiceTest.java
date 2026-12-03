package com.interviewcopilot.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.interviewcopilot.ai.AiAdapterFactory;
import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.ProbeResult;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;
import com.interviewcopilot.provider.dto.ProviderProbeResponse;

/**
 * UT-AI-003：探针结果映射（ok/latency/错误码分支）与"优先模型列表"决策。
 *
 * <p>用 Mockito 替身隔离真实网络：只验证 {@link ProviderProbeService} 的编排与映射。
 */
class ProviderProbeServiceTest {

    private AiAdapterFactory factory;
    private AiProtocolAdapter adapter;
    private ProviderRuntimeConfig cfg;

    @BeforeEach
    void setUp() {
        factory = mock(AiAdapterFactory.class);
        adapter = mock(AiProtocolAdapter.class);
        cfg = new ProviderRuntimeConfig(
                1L, "openai", ProviderProtocol.OPENAI_COMPATIBLE,
                "https://api.example.com/v1", "sk-probe-1234", null, java.util.Map.of(), null, null);

        when(factory.runtimeConfig(anyLong(), any())).thenReturn(cfg);
        when(factory.adapterFor(ProviderProtocol.OPENAI_COMPATIBLE)).thenReturn(adapter);
    }

    private ProviderProbeService service(long probeTimeoutMs) {
        return new ProviderProbeService(factory, probeTimeoutMs);
    }

    @Test
    void returnsOkWithModelsAndNonNegativeLatency() {
        when(adapter.testConnection(any()))
                .thenReturn(ProbeResult.ok(120, List.of("gpt-4o", "gpt-4o-mini")));

        ProviderProbeResponse response = service(30_000).probe(1L);

        assertThat(response.ok()).isTrue();
        assertThat(response.latencyMs()).isGreaterThanOrEqualTo(0);
        assertThat(response.models()).containsExactly("gpt-4o", "gpt-4o-mini");
    }

    @Test
    void omitsModelsWhenAdapterReturnsNone() {
        when(adapter.testConnection(any())).thenReturn(ProbeResult.ok(80));

        ProviderProbeResponse response = service(30_000).probe(1L);

        assertThat(response.ok()).isTrue();
        assertThat(response.models()).isNull();
    }

    @Test
    void authFailureMapsToAuthFailed() {
        when(adapter.testConnection(any()))
                .thenThrow(new AiProviderException(ErrorCode.AI_PROVIDER_AUTH_FAILED, false, 401));

        assertThatThrownBy(() -> service(30_000).probe(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_AUTH_FAILED));
    }

    @Test
    void connectFailureMapsToConnectFailed() {
        when(adapter.testConnection(any()))
                .thenThrow(new AiProviderException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, null));

        assertThatThrownBy(() -> service(30_000).probe(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_CONNECT_FAILED));
    }

    @Test
    void rateLimitMapsToRateLimited() {
        when(adapter.testConnection(any()))
                .thenThrow(new AiProviderException(ErrorCode.AI_PROVIDER_RATE_LIMITED, true, 429, 2000L));

        assertThatThrownBy(() -> service(30_000).probe(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED));
    }

    @Test
    void unsupportedModelListMapsToBadResponse() {
        when(adapter.testConnection(any()))
                .thenThrow(new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, 404));

        assertThatThrownBy(() -> service(30_000).probe(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    @Test
    void probeTimeoutIsIndependentFromConversationTimeout() {
        when(adapter.testConnection(any())).thenAnswer(invocation -> {
            Thread.sleep(5_000); // 模拟上游长时间不响应
            return ProbeResult.ok(1);
        });

        long startedAt = System.currentTimeMillis();
        assertThatThrownBy(() -> service(300).probe(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_TIMEOUT));
        long elapsed = System.currentTimeMillis() - startedAt;

        // 300ms 上限；允许调度开销，但必须远小于 5s
        assertThat(elapsed).isLessThan(2_000);
    }

    @Test
    void adapterReturnsNullResultMapsToBadResponse() {
        when(adapter.testConnection(any())).thenReturn(null);

        assertThatThrownBy(() -> service(30_000).probe(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_BAD_RESPONSE));
    }

    @Test
    void missingCredentialPropagatesKeyUnavailable() {
        when(factory.runtimeConfig(anyLong(), any()))
                .thenThrow(new BusinessException(ErrorCode.CONFIG_KEY_UNAVAILABLE, "未配置"));

        assertThatThrownBy(() -> service(30_000).probe(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.CONFIG_KEY_UNAVAILABLE));
    }

    @Test
    void disabledProviderPropagatesDisabled() {
        when(factory.runtimeConfig(anyLong(), any()))
                .thenThrow(new BusinessException(ErrorCode.AI_PROVIDER_DISABLED, "已禁用"));

        assertThatThrownBy(() -> service(30_000).probe(1L))
                .isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).code())
                        .isEqualTo(ErrorCode.AI_PROVIDER_DISABLED));
    }
}
