package com.interviewcopilot.provider.dto;

import java.util.Map;

/**
 * 供应商响应（API.md §5.3.1/5.3.3）。
 *
 * <p>**字段白名单**：绝不含 {@code apiKey}、{@code credentialRef}，也不含密钥长度等可推断信息。
 * 凭据相关只有 {@code hasCredential} 与 {@code keyHint}（末 4 位）。
 */
public record ProviderResponse(
        long id,
        String code,
        String name,
        String protocol,
        String baseUrl,
        String keyHint,
        boolean hasCredential,
        Map<String, String> extraHeaders,
        boolean enabled,
        boolean isBuiltin,
        int sortOrder,
        int modelCount,
        String createdAt,
        String updatedAt
) {
}
