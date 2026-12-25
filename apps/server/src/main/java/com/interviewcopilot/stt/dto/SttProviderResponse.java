package com.interviewcopilot.stt.dto;

/**
 * STT 供应商响应（TASK-084）。
 *
 * <p>**不回显 API Key，也不返回 credentialRef**；只返回 {@code hasCredential} 与末 4 位 {@code keyHint}。
 */
public record SttProviderResponse(
        long id,
        String code,
        String name,
        String protocol,
        String baseUrl,
        String language,
        boolean hasCredential,
        String keyHint,
        boolean enabled,
        boolean isBuiltin,
        int sortOrder,
        String createdAt,
        String updatedAt) {
}
