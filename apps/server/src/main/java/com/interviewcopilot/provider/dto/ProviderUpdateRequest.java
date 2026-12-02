package com.interviewcopilot.provider.dto;

import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 更新供应商请求（API.md §5.3.4）：部分更新。
 *
 * <p>字段为 {@code null} 表示**不修改**；{@code extraHeaders} 传 {@code {}} 表示清空，
 * 省略表示保持原值。{@code code} 与 {@code isBuiltin} 不可修改（传了也忽略并返回 400）。
 */
public record ProviderUpdateRequest(
        @Size(max = 64, message = "name 最长 64 个字符")
        String name,

        @Pattern(regexp = "OPENAI_COMPATIBLE|ANTHROPIC|GEMINI", message = "protocol 取值非法")
        String protocol,

        @Size(max = 512, message = "baseUrl 过长")
        String baseUrl,

        /** 非空则覆盖凭据；省略或空字符串表示保留原凭据。 */
        String apiKey,

        Map<String, String> extraHeaders,

        Boolean enabled,

        @Min(value = 0, message = "sortOrder 不能为负数")
        @Max(value = 100000, message = "sortOrder 过大")
        Integer sortOrder,

        /** 仅用于检测"尝试修改 code"：非 null 即视为非法请求。 */
        String code,

        /** 仅用于检测"尝试修改 isBuiltin"：非 null 即视为非法请求。 */
        Boolean isBuiltin
) {
}
