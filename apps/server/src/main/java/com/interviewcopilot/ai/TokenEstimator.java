package com.interviewcopilot.ai;

import org.springframework.stereotype.Component;

/**
 * Token 估算器（基线 §8）：{@code ceil(字符数 / 4)}。
 *
 * <p>V0.1 不引入 tokenizer（避免为每个供应商维护词表）；估算结果必须标记
 * {@code usage_estimated=1}，前端与日志据此区分"真实用量"与"估算用量"。
 */
@Component
public class TokenEstimator {

    private static final int CHARS_PER_TOKEN = 4;

    /** 估算单段文本的 token 数；空文本为 0。 */
    public int estimate(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return (text.length() + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN;
    }

    /** 估算多条文本之和。 */
    public int estimateAll(Iterable<String> texts) {
        if (texts == null) {
            return 0;
        }
        int total = 0;
        for (String text : texts) {
            total += estimate(text);
        }
        return total;
    }

    public int charsPerToken() {
        return CHARS_PER_TOKEN;
    }
}
