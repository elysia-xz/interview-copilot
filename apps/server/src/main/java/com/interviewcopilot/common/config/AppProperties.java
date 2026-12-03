package com.interviewcopilot.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 应用可调参数（基线 §8 的超时/重试口径 + 上下文装配上限）。
 *
 * <p>全部带安全默认值，可通过 {@code application.yml} 的 {@code app.*} 覆盖。
 */
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** 应用展示版本（health.version 来源）。 */
    private String version = "0.1.0";

    private final Ai ai = new Ai();
    private final Chat chat = new Chat();

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public Ai getAi() {
        return ai;
    }

    public Chat getChat() {
        return chat;
    }

    /** AI 调用参数（基线 §8：连接 10s / 首包 30s / 空闲 60s / 总 300s；重试 ≤2）。 */
    public static class Ai {
        private int connectTimeoutMs = 10_000;
        private int firstByteTimeoutMs = 30_000;
        private int idleTimeoutMs = 60_000;
        private int totalTimeoutMs = 300_000;
        private int maxRetries = 2;
        private int retryBackoffMs = 500;
        private int maxRetryAfterMs = 10_000;
        /** 连通性测试的整体超时（TASK-023：独立于对话超时，默认 30 s）。 */
        private int probeTimeoutMs = 30_000;

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getFirstByteTimeoutMs() {
            return firstByteTimeoutMs;
        }

        public void setFirstByteTimeoutMs(int firstByteTimeoutMs) {
            this.firstByteTimeoutMs = firstByteTimeoutMs;
        }

        public int getIdleTimeoutMs() {
            return idleTimeoutMs;
        }

        public void setIdleTimeoutMs(int idleTimeoutMs) {
            this.idleTimeoutMs = idleTimeoutMs;
        }

        public int getTotalTimeoutMs() {
            return totalTimeoutMs;
        }

        public void setTotalTimeoutMs(int totalTimeoutMs) {
            this.totalTimeoutMs = totalTimeoutMs;
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
        }

        public int getRetryBackoffMs() {
            return retryBackoffMs;
        }

        public void setRetryBackoffMs(int retryBackoffMs) {
            this.retryBackoffMs = retryBackoffMs;
        }

        public int getMaxRetryAfterMs() {
            return maxRetryAfterMs;
        }

        public int getProbeTimeoutMs() {
            return probeTimeoutMs;
        }

        public void setProbeTimeoutMs(int probeTimeoutMs) {
            this.probeTimeoutMs = probeTimeoutMs;
        }

        public void setMaxRetryAfterMs(int maxRetryAfterMs) {
            this.maxRetryAfterMs = maxRetryAfterMs;
        }
    }

    /** 对话上下文装配参数。 */
    public static class Chat {
        private int contextMessageLimit = 20;

        public int getContextMessageLimit() {
            return contextMessageLimit;
        }

        public void setContextMessageLimit(int contextMessageLimit) {
            this.contextMessageLimit = contextMessageLimit;
        }
    }
}
