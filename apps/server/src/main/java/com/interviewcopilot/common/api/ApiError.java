package com.interviewcopilot.common.api;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 统一失败信息。
 *
 * @param code    稳定错误码（见 {@code ErrorCode}），客户端以此分支
 * @param message 面向用户的中文提示（不含堆栈、SQL、上游原始报文）
 * @param details 可空附加信息，如 {@code fields:[{field,message}]}
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(String code, String message, Map<String, Object> details) {

    public ApiError {
        if (details == null) {
            details = Map.of();
        }
    }

    public static ApiError of(String code, String message) {
        return new ApiError(code, message, Map.of());
    }
}
