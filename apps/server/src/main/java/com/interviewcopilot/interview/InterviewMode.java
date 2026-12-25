package com.interviewcopilot.interview;

import java.util.Locale;

/** 面试会话模式（TASK-081；沿用 V3 `interview_session.mode`）。 */
public enum InterviewMode {

    /** 实时辅助（非模拟面试）。 */
    LIVE_ASSIST("QA"),

    /** 模拟面试：对应 `chat_session.scene='MOCK_INTERVIEW'`。 */
    MOCK_INTERVIEW("MOCK_INTERVIEW");

    private final String chatScene;

    InterviewMode(String chatScene) {
        this.chatScene = chatScene;
    }

    /** 与 chat_session.scene 的映射。 */
    public String chatScene() {
        return chatScene;
    }

    /** 严格解析；空值默认 MOCK_INTERVIEW（本任务是“创建模拟面试”）。 */
    public static InterviewMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return MOCK_INTERVIEW;
        }
        try {
            return InterviewMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("mode 须为 LIVE_ASSIST 或 MOCK_INTERVIEW");
        }
    }
}
