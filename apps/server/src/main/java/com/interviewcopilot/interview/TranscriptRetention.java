package com.interviewcopilot.interview;

import java.util.Locale;

/** 面试文字记录留存策略（TASK-081 / ADR-026）。默认 DISCARD。 */
public enum TranscriptRetention {

    /** 结束面试时物理删除会话与消息，DB 不留残留。 */
    DISCARD,

    /** 结束后面试消息按时间序留存。 */
    SAVE;

    /** 严格解析；空值默认 DISCARD，非法值抛 IllegalArgumentException。 */
    public static TranscriptRetention parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return DISCARD;
        }
        try {
            return TranscriptRetention.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("transcriptRetention 须为 DISCARD 或 SAVE");
        }
    }
}
