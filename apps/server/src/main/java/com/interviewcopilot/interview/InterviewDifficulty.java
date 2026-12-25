package com.interviewcopilot.interview;

import java.util.Locale;

/** 模拟面试难度（TASK-081；可空）。 */
public enum InterviewDifficulty {

    JUNIOR, MID, SENIOR;

    /** 严格解析；空值返回 null，非法值抛 IllegalArgumentException。 */
    public static InterviewDifficulty parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return InterviewDifficulty.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("difficulty 须为 JUNIOR、MID 或 SENIOR");
        }
    }
}
