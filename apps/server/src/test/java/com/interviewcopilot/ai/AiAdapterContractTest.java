package com.interviewcopilot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.ai.adapter.AiProtocolAdapter;
import com.interviewcopilot.ai.adapter.ProviderProtocol;
import com.interviewcopilot.ai.adapter.model.AiChatRequest;
import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.ai.adapter.model.AiStreamEvent;
import com.interviewcopilot.ai.adapter.model.CancellationToken;
import com.interviewcopilot.ai.adapter.model.ProbeResult;
import com.interviewcopilot.ai.adapter.model.ProviderRuntimeConfig;
import com.interviewcopilot.ai.adapter.model.RemoteModel;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-AI-001：适配器 SPI 签名、sealed 事件、运行时配置脱敏、异常归一化、Token 估算。
 */
class AiAdapterContractTest {

    @Test
    void adapterInterfaceMatchesBaselineSignature() throws Exception {
        Method stream = AiProtocolAdapter.class.getMethod(
                "streamChat",
                ProviderRuntimeConfig.class,
                AiChatRequest.class,
                java.util.function.Consumer.class,
                CancellationToken.class);
        assertThat(stream.getReturnType()).isEqualTo(void.class);

        assertThat(AiProtocolAdapter.class.getMethod("protocol").getReturnType())
                .isEqualTo(ProviderProtocol.class);
        assertThat(AiProtocolAdapter.class.getMethod("testConnection", ProviderRuntimeConfig.class).getReturnType())
                .isEqualTo(ProbeResult.class);
        assertThat(AiProtocolAdapter.class.getMethod("listModels", ProviderRuntimeConfig.class).getReturnType())
                .isEqualTo(List.class);
    }

    @Test
    void streamEventIsSealedWithFourPermittedTypes() {
        assertThat(AiStreamEvent.class.isSealed()).isTrue();
        assertThat(AiStreamEvent.class.getPermittedSubclasses())
                .extracting(Class::getSimpleName)
                .containsExactlyInAnyOrder("TextDelta", "ReasoningDelta", "Usage", "Completed");
    }

    @Test
    void usageCarriesEstimatedFlagAndTotal() {
        AiStreamEvent.Usage usage = new AiStreamEvent.Usage(10, 5, true);
        assertThat(usage.totalTokens()).isEqualTo(15);
        assertThat(usage.estimated()).isTrue();
    }

    @Test
    void completedDefaultsToStopWhenBlank() {
        assertThat(new AiStreamEvent.Completed(null).finishReason()).isEqualTo("stop");
        assertThat(new AiStreamEvent.Completed("length").finishReason()).isEqualTo("length");
    }

    @Test
    void runtimeConfigNeverLeaksKeyInToString() {
        ProviderRuntimeConfig config = new ProviderRuntimeConfig(
                2L, "deepseek", ProviderProtocol.OPENAI_COMPATIBLE, "https://api.deepseek.com/v1",
                "sk-super-secret-key-1234", "deepseek-chat",
                Map.of("X-Tenant", "team-a"), 0.7, 2048);

        String text = config.toString();
        assertThat(text).doesNotContain("sk-super-secret-key-1234");
        assertThat(text).contains("apiKey=****");
        assertThat(text).contains("providerCode=deepseek");
        // 只显示附加头的键名，不显示值
        assertThat(text).contains("X-Tenant");
        assertThat(config.hasApiKey()).isTrue();
    }

    @Test
    void runtimeConfigWithoutKeyShowsNone() {
        ProviderRuntimeConfig config = new ProviderRuntimeConfig(
                1L, "openai", ProviderProtocol.OPENAI_COMPATIBLE, "https://api.openai.com/v1",
                null, "gpt-4o", Map.of(), null, null);
        assertThat(config.toString()).contains("apiKey=none");
        assertThat(config.hasApiKey()).isFalse();
    }

    @Test
    void providerExceptionCarriesStableCodeAndRetryFlag() {
        AiProviderException error = new AiProviderException(
                ErrorCode.AI_PROVIDER_RATE_LIMITED, true, 429, 3000L);

        assertThat(error.errorCode()).isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
        assertThat(error.retryable()).isTrue();
        assertThat(error.upstreamStatus()).isEqualTo(429);
        assertThat(error.retryAfterMs()).isEqualTo(3000L);
        assertThat(error.summary()).contains("AI_PROVIDER_RATE_LIMITED").contains("429");
        assertThat(error.diagnostics()).containsEntry("upstreamStatus", 429);
        // 转换为业务异常后仍是同一错误码
        assertThat(error.toBusinessException().code()).isEqualTo(ErrorCode.AI_PROVIDER_RATE_LIMITED);
    }

    @Test
    void providerExceptionMessageHasNoUpstreamBody() {
        AiProviderException error = new AiProviderException(
                ErrorCode.AI_PROVIDER_AUTH_FAILED, false, 401);
        assertThat(error.getMessage()).doesNotContain("sk-").doesNotContain("Invalid API key");
        assertThatThrownBy(() -> {
            throw error;
        }).hasMessageNotContaining("Bearer");
    }

    @Test
    void protocolParsingIsCaseInsensitiveAndRejectsUnknown() {
        assertThat(ProviderProtocol.fromCode("openai_compatible"))
                .isEqualTo(ProviderProtocol.OPENAI_COMPATIBLE);
        assertThat(ProviderProtocol.fromCode(" ANTHROPIC ")).isEqualTo(ProviderProtocol.ANTHROPIC);
        assertThat(ProviderProtocol.fromCode("gemini")).isEqualTo(ProviderProtocol.GEMINI);
        assertThat(ProviderProtocol.fromCode("OPENAI")).isNull();
        assertThat(ProviderProtocol.fromCode(null)).isNull();
    }

    @Test
    void chatRequestNormalizesMessages() {
        AiChatRequest request = AiChatRequest.singleUser("hello", 0.5, 1024);
        assertThat(request.messages()).hasSize(1);
        assertThat(request.messages().get(0).role()).isEqualTo(AiChatRequest.ChatMessage.USER);
        assertThat(request.stream()).isTrue();

        AiChatRequest empty = new AiChatRequest(null, null, null, true);
        assertThat(empty.messages()).isEmpty();
    }

    @Test
    void remoteModelDefaultsDisplayName() {
        RemoteModel model = RemoteModel.of("gpt-4o");
        assertThat(model.displayName()).isEqualTo("gpt-4o");
        assertThatThrownBy(() -> new RemoteModel(" ", null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void probeResultVariants() {
        assertThat(ProbeResult.ok(120, List.of("a", "b")).modelKeys()).containsExactly("a", "b");
        assertThat(ProbeResult.failed(80).ok()).isFalse();
    }

    @Test
    void tokenEstimatorUsesCeilDivFour() {
        TokenEstimator estimator = new TokenEstimator();
        assertThat(estimator.estimate("")).isZero();
        assertThat(estimator.estimate(null)).isZero();
        assertThat(estimator.estimate("a")).isEqualTo(1);      // ceil(1/4)
        assertThat(estimator.estimate("abcd")).isEqualTo(1);   // ceil(4/4)
        assertThat(estimator.estimate("abcde")).isEqualTo(2);  // ceil(5/4)
        assertThat(estimator.estimate("x".repeat(100))).isEqualTo(25);
        assertThat(estimator.estimateAll(Arrays.asList("abcd", "abcde"))).isEqualTo(3);
    }
}
