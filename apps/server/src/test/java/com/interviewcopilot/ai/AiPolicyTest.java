package com.interviewcopilot.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.common.config.AppProperties;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * UT-AI-002：超时策略默认值/覆盖/非法校验；重试策略边界（含 429 Retry-After 上限）。
 */
class AiPolicyTest {

    private static AppProperties defaults() {
        return new AppProperties();
    }

    private static AppProperties custom(int connect, int firstByte, int idle, int total,
                                        int maxRetries, int backoff, int maxRetryAfter) {
        AppProperties properties = new AppProperties();
        AppProperties.Ai ai = properties.getAi();
        ai.setConnectTimeoutMs(connect);
        ai.setFirstByteTimeoutMs(firstByte);
        ai.setIdleTimeoutMs(idle);
        ai.setTotalTimeoutMs(total);
        ai.setMaxRetries(maxRetries);
        ai.setRetryBackoffMs(backoff);
        ai.setMaxRetryAfterMs(maxRetryAfter);
        return properties;
    }

    // ---- TimeoutPolicy ----

    @Test
    void timeoutsFollowBaselineDefaults() {
        TimeoutPolicy policy = new TimeoutPolicy(defaults());

        assertThat(policy.connectTimeoutMs()).isEqualTo(10_000);
        assertThat(policy.firstByteTimeoutMs()).isEqualTo(30_000);
        assertThat(policy.idleTimeoutMs()).isEqualTo(60_000);
        assertThat(policy.totalTimeoutMs()).isEqualTo(300_000);
    }

    @Test
    void timeoutsCanBeOverridden() {
        TimeoutPolicy policy = new TimeoutPolicy(custom(1_000, 2_000, 3_000, 4_000, 2, 500, 10_000));

        assertThat(policy.connectTimeoutMs()).isEqualTo(1_000);
        assertThat(policy.firstByteTimeoutMs()).isEqualTo(2_000);
        assertThat(policy.idleTimeoutMs()).isEqualTo(3_000);
        assertThat(policy.totalTimeoutMs()).isEqualTo(4_000);
    }

    @Test
    void invalidTimeoutsFailFast() {
        assertThatThrownBy(() -> new TimeoutPolicy(custom(0, 30_000, 60_000, 300_000, 2, 500, 10_000)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("connect-timeout-ms");

        // 连接超时 > 首包超时
        assertThatThrownBy(() -> new TimeoutPolicy(custom(20_000, 10_000, 60_000, 300_000, 2, 500, 10_000)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("first-byte");

        // 首包超时 > 总超时
        assertThatThrownBy(() -> new TimeoutPolicy(custom(1_000, 40_000, 20_000, 30_000, 2, 500, 10_000)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("total-timeout-ms");

        // 空闲超时 > 总超时
        assertThatThrownBy(() -> new TimeoutPolicy(custom(1_000, 2_000, 50_000, 40_000, 2, 500, 10_000)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("idle-timeout-ms");
    }

    // ---- RetryPolicy ----

    private static AiProviderException retryable429(long retryAfterMs) {
        return new AiProviderException(ErrorCode.AI_PROVIDER_RATE_LIMITED, true, 429, retryAfterMs);
    }

    @Test
    void retriesOnlyWhenNoDeltaAndRetryable() {
        RetryPolicy policy = new RetryPolicy(defaults());
        AiProviderException transientError = new AiProviderException(
                ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, null);

        assertThat(policy.shouldRetry(transientError, false, 0)).isTrue();
        assertThat(policy.shouldRetry(transientError, false, 1)).isTrue();
        // 已达最大重试次数（默认 2）
        assertThat(policy.shouldRetry(transientError, false, 2)).isFalse();
        // 已产生 delta → 不重试
        assertThat(policy.shouldRetry(transientError, true, 0)).isFalse();
        // 明确不可重试
        AiProviderException fatal = new AiProviderException(ErrorCode.AI_PROVIDER_AUTH_FAILED, false, 401);
        assertThat(policy.shouldRetry(fatal, false, 0)).isFalse();
    }

    @Test
    void backoffFollowsBaselineSequence() {
        RetryPolicy policy = new RetryPolicy(defaults());

        assertThat(policy.baseDelayMillis(0)).isEqualTo(500);
        assertThat(policy.baseDelayMillis(1)).isEqualTo(1000);
        assertThat(policy.baseDelayMillis(2)).isEqualTo(2000);

        // 带抖动：不小于基准，且不超过基准的 120%
        for (int i = 0; i < 50; i++) {
            long delay = policy.delayMillis(
                    new AiProviderException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, null), 0);
            assertThat(delay).isBetween(500L, 600L);
        }
    }

    @Test
    void rateLimitUsesRetryAfterWithCap() {
        RetryPolicy policy = new RetryPolicy(defaults());

        // 3 s：直接采用
        assertThat(policy.delayMillis(retryable429(3_000L), 0)).isEqualTo(3_000L);
        // 30 s：被上限 10 s 截断
        assertThat(policy.delayMillis(retryable429(30_000L), 0)).isEqualTo(10_000L);
        // 负值按 0 处理
        assertThat(policy.delayMillis(retryable429(-5L), 0)).isZero();
    }

    @Test
    void maxRetriesCanBeZero() {
        RetryPolicy policy = new RetryPolicy(custom(10_000, 30_000, 60_000, 300_000, 0, 500, 10_000));
        AiProviderException error = new AiProviderException(
                ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, null);

        assertThat(policy.maxRetries()).isZero();
        assertThat(policy.shouldRetry(error, false, 0)).isFalse();
    }
}
