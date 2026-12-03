package com.interviewcopilot.ai.adapter.gemini;

import java.util.Locale;

import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * Gemini 错误映射（TASK-022 / AI-INTEGRATION.md §7.6）。
 *
 * <p>Gemini 的错误体形如：
 * <pre>{@code {"error":{"code":400,"message":"API key not valid","status":"INVALID_ARGUMENT"}}}</pre>
 * 因此除 HTTP 状态码外，还会参考 {@code error.status} 字符串。
 *
 * <p>**安全**：判定只读取状态码与 status 关键字，不把报文/Key 放进异常。
 */
public final class GeminiErrorMapper {

    private GeminiErrorMapper() {
    }

    public static AiProviderException fromStatus(int status, String bodySnippet, Long retryAfterMs) {
        String hint = bodySnippet == null ? "" : bodySnippet.toLowerCase(Locale.ROOT);

        // 1) 鉴权类：401/403，以及 400 + "API key"（Gemini 对无效 Key 返回 400）
        if (status == 401 || status == 403
                || hint.contains("unauthenticated")
                || hint.contains("permission_denied")
                || (status == 400 && (hint.contains("api key") || hint.contains("api_key")))) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_AUTH_FAILED, false, status, null);
        }

        // 2) 限流/配额
        if (status == 429 || hint.contains("resource_exhausted") || hint.contains("quota")) {
            return new AiProviderException(
                    ErrorCode.AI_PROVIDER_RATE_LIMITED, true, status, retryAfterMs);
        }

        // 3) 超时
        if (status == 408 || status == 504 || hint.contains("deadline_exceeded")) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, status, null);
        }

        // 4) 5xx：可重试
        if (status >= 500 || hint.contains("unavailable") || hint.contains("internal")) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, status, null);
        }

        // 5) 上下文超限
        if (hint.contains("token count") || hint.contains("too long") || hint.contains("exceeds")) {
            return new AiProviderException(
                    ErrorCode.AI_PROVIDER_CONTEXT_TOO_LONG, false, status, null);
        }

        // 6) 其它 4xx：请求/响应非法
        return new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, status, null);
    }

    public static AiProviderException fromNetworkError(String exceptionType) {
        if (exceptionType != null && exceptionType.contains("Timeout")) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
        }
        return new AiProviderException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, null, null);
    }
}
