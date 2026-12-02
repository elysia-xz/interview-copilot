package com.interviewcopilot.provider.dto;

/**
 * 聚合模型视图（API.md §5.4.3）：在模型字段基础上补充供应商信息，供问答页模型选择器使用。
 */
public record AggregatedModelResponse(
        long id,
        long providerId,
        String providerCode,
        String providerName,
        String protocol,
        String modelKey,
        String displayName,
        Integer contextWindow,
        Integer maxOutputTokens,
        boolean supportsStream,
        boolean supportsReasoning,
        double defaultTemperature,
        boolean isDefault,
        boolean enabled,
        int sortOrder
) {
}
