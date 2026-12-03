package com.interviewcopilot.chat.dto;

/**
 * 消息响应（API.md §5.7.1 公共字段）。
 */
public record MessageResponse(
        long id,
        long sessionId,
        int seq,
        String role,
        String content,
        String reasoningContent,
        String status,
        Long providerId,
        String modelKey,
        Integer promptTokens,
        Integer completionTokens,
        Integer latencyMs,
        String errorCode,
        String errorMessage,
        String createdAt) {
}
