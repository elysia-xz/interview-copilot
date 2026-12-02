package com.interviewcopilot.common.api;

import org.slf4j.MDC;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import com.interviewcopilot.common.logging.TraceIdFilter;

/**
 * 自动为统一信封补齐 traceId（API.md §2.1：成功与失败响应都必须携带 traceId）。
 *
 * <p>Controller 无需手工传 traceId；若已显式赋值则保持不变。
 */
@RestControllerAdvice
public class TraceIdResponseAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(
            Object body,
            MethodParameter returnType,
            MediaType selectedContentType,
            Class selectedConverterType,
            ServerHttpRequest request,
            ServerHttpResponse response) {

        if (body instanceof ApiResponse<?> apiResponse && apiResponse.traceId() == null) {
            return new ApiResponse<>(
                    apiResponse.success(),
                    apiResponse.data(),
                    apiResponse.error(),
                    MDC.get(TraceIdFilter.TRACE_ID_MDC_KEY));
        }
        return body;
    }
}
