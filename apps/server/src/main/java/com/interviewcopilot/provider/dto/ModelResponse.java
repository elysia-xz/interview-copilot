package com.interviewcopilot.provider.dto;

/**
 * 模型响应（API.md §5.3.7–5.3.9、§5.4.1）。
 *
 * <p>不含任何密钥信息（模型层不涉及凭据）。
 */
public record ModelResponse(
        long id,
        long providerId,
        String modelKey,
        String displayName,
        Integer contextWindow,
        Integer maxOutputTokens,
        boolean supportsStream,
        boolean supportsReasoning,
        double defaultTemperature,
        boolean isDefault,
        boolean enabled,
        int sortOrder,
        String createdAt,
        String updatedAt
) {
}
