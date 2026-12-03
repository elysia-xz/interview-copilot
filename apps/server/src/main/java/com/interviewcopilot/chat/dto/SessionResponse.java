package com.interviewcopilot.chat.dto;

/**
 * 会话响应（API.md §5.6）。
 *
 * @param systemPrompt 会话级系统提示词覆盖（可为 {@code null}）
 */
public record SessionResponse(
        long id,
        String title,
        String scene,
        Long providerId,
        String modelKey,
        String promptCode,
        String systemPrompt,
        int messageCount,
        boolean pinned,
        boolean archived,
        String createdAt,
        String updatedAt,
        String lastMessageAt) {
}
