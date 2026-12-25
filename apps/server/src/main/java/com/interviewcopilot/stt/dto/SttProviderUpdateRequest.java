package com.interviewcopilot.stt.dto;

import jakarta.validation.constraints.Size;

/** 更新 STT 供应商（TASK-084）：部分更新；{@code code} 创建后不可改；空 {@code apiKey} 不覆盖。 */
public record SttProviderUpdateRequest(
        @Size(max = 120, message = "name 过长") String name,
        String protocol,
        @Size(max = 500, message = "baseUrl 过长") String baseUrl,
        @Size(max = 20, message = "language 过长") String language,
        @Size(max = 512, message = "apiKey 过长") String apiKey,
        Boolean enabled,
        Integer sortOrder,
        String code) {
}
