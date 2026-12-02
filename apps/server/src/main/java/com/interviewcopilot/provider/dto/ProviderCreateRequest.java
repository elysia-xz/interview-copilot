package com.interviewcopilot.provider.dto;

import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建供应商请求（API.md §5.3.2）。
 *
 * <p>校验分两层：字段级用 Bean Validation（自动产生 {@code details.fields}），
 * 业务级（code 唯一、协议与 baseUrl 组合）在 Service 内完成。
 */
public record ProviderCreateRequest(
        @NotBlank(message = "code 不能为空")
        @Size(min = 2, max = 32, message = "code 长度需在 2–32 之间")
        @Pattern(regexp = "^[a-z0-9][a-z0-9-]*$", message = "code 只允许小写字母、数字与连字符，且以字母或数字开头")
        String code,

        @NotBlank(message = "name 不能为空")
        @Size(max = 64, message = "name 最长 64 个字符")
        String name,

        @NotBlank(message = "protocol 不能为空")
        @Pattern(regexp = "OPENAI_COMPATIBLE|ANTHROPIC|GEMINI", message = "protocol 取值非法")
        String protocol,

        /** 允许为空（自定义兼容端点由用户后续填写）。 */
        @Size(max = 512, message = "baseUrl 过长")
        String baseUrl,

        /** 明文 Key，可选；服务端写入凭据存储后不再返回。 */
        String apiKey,

        /** 附加请求头；{@code null} 表示不设置。 */
        Map<String, String> extraHeaders,

        Boolean enabled,

        @Min(value = 0, message = "sortOrder 不能为负数")
        @Max(value = 100000, message = "sortOrder 过大")
        Integer sortOrder
) {
}
