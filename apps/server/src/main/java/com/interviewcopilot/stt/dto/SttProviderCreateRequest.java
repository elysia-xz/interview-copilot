package com.interviewcopilot.stt.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建 STT 供应商（TASK-084）。
 *
 * <p>{@code code} 仅允许小写字母/数字/连字符；{@code apiKey} 可空（无 Key 也能保存配置，
 * 但测试/转写会返回 {@code CONFIG_KEY_UNAVAILABLE}）。
 */
public record SttProviderCreateRequest(
        @NotBlank(message = "code 不能为空")
        @Size(max = 64, message = "code 过长")
        String code,

        @NotBlank(message = "name 不能为空")
        @Size(max = 120, message = "name 过长")
        String name,

        String protocol,

        @Size(max = 500, message = "baseUrl 过长")
        String baseUrl,

        @Size(max = 20, message = "language 过长")
        String language,

        @Size(max = 512, message = "apiKey 过长")
        String apiKey,

        Boolean enabled,
        Integer sortOrder) {
}
