package com.interviewcopilot.ai;

import java.util.concurrent.ThreadLocalRandom;

import org.springframework.stereotype.Component;

import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.common.config.AppProperties;

/**
 * AI 调用重试策略（基线 §8）。
 *
 * <p>规则（逐条对应验收标准）：
 * <ol>
 *   <li>仅当**尚未产生任何 delta** 且异常标记 {@code retryable=true} 时才允许重试；</li>
 *   <li>最多重试 {@code app.ai.max-retries} 次（默认 2）；</li>
 *   <li>退避 500 ms、1500 ms（`base * 2^attempt`），叠加 ≤20% 抖动；</li>
 *   <li>429 且带 {@code Retry-After} 时优先使用，但**上限 10 s**；</li>
 *   <li>流中断（已产生 delta 后失败）**不重试**，避免重复内容。</li>
 * </ol>
 */
@Component
public class RetryPolicy {

    private static final long MAX_BACKOFF_MS = 30_000L;
    private static final double JITTER_RATIO = 0.2;

    private final int maxRetries;
    private final int baseBackoffMs;
    private final int maxRetryAfterMs;

    public RetryPolicy(AppProperties properties) {
        AppProperties.Ai ai = properties.getAi();
        this.maxRetries = Math.max(0, ai.getMaxRetries());
        this.baseBackoffMs = Math.max(1, ai.getRetryBackoffMs());
        this.maxRetryAfterMs = Math.max(0, ai.getMaxRetryAfterMs());
    }

    public int maxRetries() {
        return maxRetries;
    }

    /**
     * 是否应重试。
     *
     * @param error          适配器抛出的异常
     * @param producedDelta  本次尝试是否已经产生 delta（正文或推理）
     * @param attempt        已重试次数（0 表示首次失败）
     */
    public boolean shouldRetry(AiProviderException error, boolean producedDelta, int attempt) {
        if (error == null || producedDelta) {
            return false;
        }
        if (!error.retryable()) {
            return false;
        }
        return attempt < maxRetries;
    }

    /**
     * 计算下一次重试前的等待时间（毫秒）。
     *
     * @param error   异常（可能携带 Retry-After）
     * @param attempt 已重试次数（0 表示首次失败后的第一次等待）
     */
    public long delayMillis(AiProviderException error, int attempt) {
        if (error != null && error.retryAfterMs() != null) {
            long hinted = Math.max(0L, error.retryAfterMs());
            return Math.min(hinted, maxRetryAfterMs);
        }
        int safeAttempt = Math.max(0, attempt);
        long exponential = (long) baseBackoffMs << Math.min(safeAttempt, 10);
        exponential = Math.min(exponential, MAX_BACKOFF_MS);
        long jitter = (long) (exponential * JITTER_RATIO * ThreadLocalRandom.current().nextDouble());
        return exponential + jitter;
    }

    /** 无抖动的基准退避（供测试断言时序边界，避免随机性干扰）。 */
    public long baseDelayMillis(int attempt) {
        int safeAttempt = Math.max(0, attempt);
        long exponential = (long) baseBackoffMs << Math.min(safeAttempt, 10);
        return Math.min(exponential, MAX_BACKOFF_MS);
    }

    public int maxRetryAfterMs() {
        return maxRetryAfterMs;
    }
}
