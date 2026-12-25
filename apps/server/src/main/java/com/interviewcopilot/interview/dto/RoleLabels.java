package com.interviewcopilot.interview.dto;

/**
 * 由 `user_role` 反推的界面标签（TASK-081 / ADR-024）。
 *
 * @param user      chat_message.role='user' 的展示标签
 * @param assistant chat_message.role='assistant' 的展示标签
 */
public record RoleLabels(String user, String assistant) {
}
