package com.interviewcopilot.provider.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 手工新增模型请求（API.md §5.3.9）。
 */
public record ModelCreateRequest(
        @NotBlank(message = "modelKey 不能为空")
        @Size(max = 128, message = "modelKey 过长")
        String modelKey,

        @NotBlank(message = "displayName 不能为空")
        @Size(max = 128, message = "displayName 过长")
        String displayName,

        @Positive(message = "contextWindow 必须为正整数")
        Integer contextWindow,

        @Positive(message = "maxOutputTokens 必须为正整数")
        Integer maxOutputTokens,

        Boolean supportsStream,
        Boolean supportsReasoning,

        @DecimalMin(value = "0.0", message = "defaultTemperature 不能小于 0")
        @DecimalMax(value = "2.0", message = "defaultTemperature 不能大于 2")
        Double defaultTemperature,

        Boolean isDefault,
        Boolean enabled,

        @Min(value = 0, message = "sortOrder 不能为负数")
        @Max(value = 100000, message = "sortOrder 过大")
        Integer sortOrder
) {
}
