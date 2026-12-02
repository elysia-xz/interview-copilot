package com.interviewcopilot.ai.adapter.anthropic;

import java.util.Locale;

import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * Anthropic 的 HTTP 错误映射（TASK-021）。
 *
 * <p>除状态码外，Anthropic 会在响应体里给出 {@code error.type}，
 * 例如 {@code overloaded_error}（应对应"限流/稍后重试"而非普通错误）。
 * 本映射器同时参考两者，但不把报文内容写入异常。
 */
public final class AnthropicErrorMapper {

    private AnthropicErrorMapper() {
    }

    public static AiProviderException fromStatus(int status, String bodySnippet, Long retryAfterMs) {
        if (status == 401 || status == 403) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_AUTH_FAILED, false, status, null);
        }
        if (status == 429) {
            return new AiProviderException(
                    ErrorCode.AI_PROVIDER_RATE_LIMITED, true, status, retryAfterMs);
        }
        if (status == 408 || status == 504) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, status, null);
        }
        if (status == 529) { // Anthropic 的 overloaded
            return new AiProviderException(ErrorCode.AI_PROVIDER_RATE_LIMITED, true, status, retryAfterMs);
        }
        if (status >= 500) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, status, null);
        }
        if (status >= 400) {
            String lower = bodySnippet == null ? "" : bodySnippet.toLowerCase(Locale.ROOT);
            if (lower.contains("overloaded")) {
                return new AiProviderException(
                        ErrorCode.AI_PROVIDER_RATE_LIMITED, true, status, retryAfterMs);
            }
            if (lower.contains("prompt is too long") || lower.contains("context")) {
                return new AiProviderException(
                        ErrorCode.AI_PROVIDER_CONTEXT_TOO_LONG, false, status, null);
            }
            return new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, status, null);
        }
        return new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, status, null);
    }

    public static AiProviderException fromNetworkError(String exceptionType) {
        if (exceptionType != null && exceptionType.contains("Timeout")) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
        }
        return new AiProviderException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, null, null);
    }
}
