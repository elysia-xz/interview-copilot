package com.interviewcopilot.ai.adapter.openai;

import java.util.Locale;

import com.interviewcopilot.ai.adapter.model.AiProviderException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * OpenAI 兼容协议的 HTTP 错误映射（TASK-020）。
 *
 * <p>映射表（基线 §7.4 / 任务卡）：
 * <table>
 *   <tr><th>上游</th><th>错误码</th><th>可重试</th></tr>
 *   <tr><td>401 / 403</td><td>AI_PROVIDER_AUTH_FAILED</td><td>否</td></tr>
 *   <tr><td>429</td><td>AI_PROVIDER_RATE_LIMITED</td><td>是（尊重 Retry-After）</td></tr>
 *   <tr><td>400/404/422 等 4xx</td><td>AI_PROVIDER_BAD_RESPONSE</td><td>否</td></tr>
 *   <tr><td>400 且报文提示 token 超限</td><td>AI_PROVIDER_CONTEXT_TOO_LONG</td><td>否</td></tr>
 *   <tr><td>5xx</td><td>AI_PROVIDER_CONNECT_FAILED</td><td>是</td></tr>
 *   <tr><td>408 / 504</td><td>AI_PROVIDER_TIMEOUT</td><td>是</td></tr>
 * </table>
 *
 * <p>**安全**：判定只读取状态码与少量关键词（"tokens" 等），
 * 绝不把上游原始报文放进异常 message。
 */
public final class OpenAiErrorMapper {

    private static final String[] TOKEN_HINTS = {
            "token", "context length", "context_length", "too long", "maximum context", "上下文"
    };

    private OpenAiErrorMapper() {
    }

    /**
     * 根据状态码与（可选的）报文片段映射异常。
     *
     * @param status        HTTP 状态码
     * @param bodySnippet   上游报文片段（仅用于关键词判定，不会进入异常信息）
     * @param retryAfterMs  上游 Retry-After 换算值（429 时可能有）
     */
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
        if (status >= 500) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, status, null);
        }
        if (status >= 400) {
            if (looksLikeTokenLimit(bodySnippet)) {
                return new AiProviderException(
                        ErrorCode.AI_PROVIDER_CONTEXT_TOO_LONG, false, status, null);
            }
            return new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, status, null);
        }
        return new AiProviderException(ErrorCode.AI_PROVIDER_BAD_RESPONSE, false, status, null);
    }

    private static boolean looksLikeTokenLimit(String bodySnippet) {
        if (bodySnippet == null || bodySnippet.isBlank()) {
            return false;
        }
        String lower = bodySnippet.toLowerCase(Locale.ROOT);
        for (String hint : TOKEN_HINTS) {
            if (lower.contains(hint)) {
                return true;
            }
        }
        return false;
    }

    /** 网络层异常（连接失败/超时）映射。 */
    public static AiProviderException fromNetworkError(String exceptionType) {
        if (exceptionType != null && exceptionType.contains("Timeout")) {
            return new AiProviderException(ErrorCode.AI_PROVIDER_TIMEOUT, true, null, null);
        }
        return new AiProviderException(ErrorCode.AI_PROVIDER_CONNECT_FAILED, true, null, null);
    }
}
