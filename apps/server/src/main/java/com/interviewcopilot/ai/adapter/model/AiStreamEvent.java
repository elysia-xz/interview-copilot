package com.interviewcopilot.ai.adapter.model;

/**
 * 归一化后的流式事件（基线 §8，sealed）。
 *
 * <p>四个实现与基线逐字对应：
 * <ul>
 *   <li>{@link TextDelta}：正文增量；</li>
 *   <li>{@link ReasoningDelta}：推理过程增量（DeepSeek/Anthropic thinking 等）；</li>
 *   <li>{@link Usage}：用量（供应商返回或本地估算，{@code estimated=true} 表示估算）；</li>
 *   <li>{@link Completed}：正常结束，携带 {@code finishReason}。</li>
 * </ul>
 */
public sealed interface AiStreamEvent
        permits AiStreamEvent.TextDelta,
                AiStreamEvent.ReasoningDelta,
                AiStreamEvent.Usage,
                AiStreamEvent.Completed {

    /** 正文增量。 */
    record TextDelta(String content) implements AiStreamEvent {
        public TextDelta {
            if (content == null) {
                content = "";
            }
        }
    }

    /** 推理过程增量。 */
    record ReasoningDelta(String content) implements AiStreamEvent {
        public ReasoningDelta {
            if (content == null) {
                content = "";
            }
        }
    }

    /**
     * 用量事件。
     *
     * @param promptTokens      输入 token（可能为 0）
     * @param completionTokens  输出 token（可能为 0）
     * @param estimated         是否为本地估算值（{@code true} 时对应 {@code usage_estimated=1}）
     */
    record Usage(int promptTokens, int completionTokens, boolean estimated) implements AiStreamEvent {

        public int totalTokens() {
            return promptTokens + completionTokens;
        }
    }

    /**
     * 完成事件。
     *
     * @param finishReason {@code stop|length|cancelled|error} 之一
     */
    record Completed(String finishReason) implements AiStreamEvent {

        public static final String STOP = "stop";
        public static final String LENGTH = "length";
        public static final String CANCELLED = "cancelled";
        public static final String ERROR = "error";

        public Completed {
            if (finishReason == null || finishReason.isBlank()) {
                finishReason = STOP;
            }
        }
    }
}
