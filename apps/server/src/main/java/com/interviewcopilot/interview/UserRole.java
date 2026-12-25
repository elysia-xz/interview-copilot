package com.interviewcopilot.interview;

import java.util.Locale;

/**
 * 用户在面试中的角色（TASK-081 / ADR-024）。
 *
 * <p>**硬规则**：UI 标签必须由 `user_role` 反推，不能按 `chat_message.role` 猜身份；
 * `role` 只是 Chat API 视角（user=界面操作者），不是“人类/候选人”视角。
 */
public enum UserRole {

    /** 用户是候选人：用户回答（role=user）/ AI 面试官提问（role=assistant）。 */
    CANDIDATE("我（候选人）", "AI 面试官"),

    /** 用户是面试官：用户提问（role=user）/ AI 以本人身份回答（role=assistant）。 */
    INTERVIEWER("我（面试官）", "AI（模拟我）");

    private final String userLabel;
    private final String assistantLabel;

    UserRole(String userLabel, String assistantLabel) {
        this.userLabel = userLabel;
        this.assistantLabel = assistantLabel;
    }

    /** 用户消息（chat_message.role='user'）在界面上的标签。 */
    public String userLabel() {
        return userLabel;
    }

    /** 助手消息（chat_message.role='assistant'）在界面上的标签。 */
    public String assistantLabel() {
        return assistantLabel;
    }

    /** 按 chat_message.role 取展示标签；未知 role 直接抛错（不静默猜测）。 */
    public String labelFor(String chatRole) {
        if ("user".equals(chatRole)) {
            return userLabel;
        }
        if ("assistant".equals(chatRole)) {
            return assistantLabel;
        }
        throw new IllegalArgumentException("未知 chat_message.role：" + chatRole);
    }

    /** 严格解析；空值默认 CANDIDATE，非法值抛 IllegalArgumentException。 */
    public static UserRole parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return CANDIDATE;
        }
        try {
            return UserRole.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("userRole 须为 CANDIDATE 或 INTERVIEWER");
        }
    }
}
