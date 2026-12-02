package com.interviewcopilot.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 统一响应信封（API.md §2.1）。
 *
 * <p>成功：{@code {success:true,data:...,traceId}}；失败：{@code {success:false,error:{...},traceId}}。
 * 通过 {@link JsonInclude.Include#NON_NULL} 保证"成功不含 error、失败不含 data"。
 *
 * @param <T> 业务数据类型
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(boolean success, T data, ApiError error, String traceId) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null, null);
    }

    public static <T> ApiResponse<T> ok(T data, String traceId) {
        return new ApiResponse<>(true, data, null, traceId);
    }

    public static <T> ApiResponse<T> fail(ApiError error, String traceId) {
        return new ApiResponse<>(false, null, error, traceId);
    }
}
