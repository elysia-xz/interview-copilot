package com.interviewcopilot.ai.adapter.model;

import java.util.Map;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * AI 供应商异常归一化（基线 §8）。
 *
 * <p>所有适配器必须把上游差异（HTTP 状态、报文、网络异常）转换为本异常，
 * 只暴露稳定错误码，**不得把上游原始报文或 API Key 放进 message**。
 *
 * <p>为什么是 class 而不是 record：适配器需要 {@code throw}/{@code catch} 它，
 * 必须继承 {@link RuntimeException}；字段与访问器保持与基线描述一致
 * （{@code errorCode} / {@code retryable} / {@code upstreamStatus}，另附可选 {@code retryAfterMs}）。
 */
public class AiProviderException extends RuntimeException {

    private final ErrorCode errorCode;
    private final boolean retryable;
    private final Integer upstreamStatus;
    private final Long retryAfterMs;

    public AiProviderException(
            ErrorCode errorCode, boolean retryable, Integer upstreamStatus, Long retryAfterMs) {
        // message 只放稳定描述，绝不放上游报文/Key
        super(errorCode == null ? "AI 调用失败" : errorCode.defaultMessage());
        if (errorCode == null) {
            throw new IllegalArgumentException("errorCode 不能为空");
        }
        this.errorCode = errorCode;
        this.retryable = retryable;
        this.upstreamStatus = upstreamStatus;
        this.retryAfterMs = retryAfterMs;
    }

    /** 三参构造（与基线 §8 的字面签名一致），无 Retry-After。 */
    public AiProviderException(ErrorCode errorCode, boolean retryable, Integer upstreamStatus) {
        this(errorCode, retryable, upstreamStatus, null);
    }

    /** 常用：可重试、无上游状态。 */
    public static AiProviderException retryable(ErrorCode code) {
        return new AiProviderException(code, true, null, null);
    }

    /** 常用：不可重试、带上游状态。 */
    public static AiProviderException fatal(ErrorCode code, Integer upstreamStatus) {
        return new AiProviderException(code, false, upstreamStatus, null);
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    public boolean retryable() {
        return retryable;
    }

    public Integer upstreamStatus() {
        return upstreamStatus;
    }

    public Long retryAfterMs() {
        return retryAfterMs;
    }

    /** 转换为业务异常（对上层暴露统一错误码与可读中文消息）。 */
    public BusinessException toBusinessException() {
        return new BusinessException(errorCode, errorCode.defaultMessage());
    }

    /** 便于日志：只含错误码/状态/是否可重试，不含任何请求内容。 */
    public String summary() {
        return "code=" + errorCode
                + (upstreamStatus == null ? "" : ", upstream=" + upstreamStatus)
                + (retryable ? ", retryable" : "");
    }

    /** 供测试/诊断使用的不可变附加信息（不含敏感内容）。 */
    public Map<String, Object> diagnostics() {
        return upstreamStatus == null ? Map.of() : Map.of("upstreamStatus", upstreamStatus);
    }
}
