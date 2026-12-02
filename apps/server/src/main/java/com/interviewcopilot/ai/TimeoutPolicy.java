package com.interviewcopilot.ai;

import org.springframework.stereotype.Component;

import com.interviewcopilot.common.config.AppProperties;

/**
 * AI 调用超时策略（基线 §8：连接 10 s / 首包 30 s / 流空闲 60 s / 整体 300 s）。
 *
 * <p>阈值全部来自 {@link AppProperties.Ai}（可由 {@code application.yml} 覆盖），
 * 并在构造时做**单调性校验**：连接 ≤ 首包 ≤ 整体，空闲 ≤ 整体；任一非正数 → 启动失败。
 * 这样配置错误会在启动期暴露，而不是在用户提问时才超时。
 */
@Component
public class TimeoutPolicy {

    private final int connectTimeoutMs;
    private final int firstByteTimeoutMs;
    private final int idleTimeoutMs;
    private final int totalTimeoutMs;

    public TimeoutPolicy(AppProperties properties) {
        AppProperties.Ai ai = properties.getAi();
        this.connectTimeoutMs = ai.getConnectTimeoutMs();
        this.firstByteTimeoutMs = ai.getFirstByteTimeoutMs();
        this.idleTimeoutMs = ai.getIdleTimeoutMs();
        this.totalTimeoutMs = ai.getTotalTimeoutMs();
        validate();
    }

    private void validate() {
        requirePositive("app.ai.connect-timeout-ms", connectTimeoutMs);
        requirePositive("app.ai.first-byte-timeout-ms", firstByteTimeoutMs);
        requirePositive("app.ai.idle-timeout-ms", idleTimeoutMs);
        requirePositive("app.ai.total-timeout-ms", totalTimeoutMs);

        if (connectTimeoutMs > firstByteTimeoutMs) {
            throw new IllegalStateException(
                    "AI 超时配置非法：connect-timeout-ms 不应大于 first-byte-timeout-ms");
        }
        if (firstByteTimeoutMs > totalTimeoutMs) {
            throw new IllegalStateException(
                    "AI 超时配置非法：first-byte-timeout-ms 不应大于 total-timeout-ms");
        }
        if (idleTimeoutMs > totalTimeoutMs) {
            throw new IllegalStateException(
                    "AI 超时配置非法：idle-timeout-ms 不应大于 total-timeout-ms");
        }
    }

    private static void requirePositive(String key, int value) {
        if (value <= 0) {
            throw new IllegalStateException("AI 超时配置非法：" + key + " 必须为正整数（当前 " + value + "）");
        }
    }

    public int connectTimeoutMs() {
        return connectTimeoutMs;
    }

    public int firstByteTimeoutMs() {
        return firstByteTimeoutMs;
    }

    public int idleTimeoutMs() {
        return idleTimeoutMs;
    }

    public int totalTimeoutMs() {
        return totalTimeoutMs;
    }
}
