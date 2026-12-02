package com.interviewcopilot.common.error;

import java.util.Map;

/**
 * 业务异常：只携带稳定错误码、可读消息与可选 details。
 *
 * <p>Controller/Service 抛此异常，由 {@link GlobalExceptionHandler} 统一转为失败信封。
 * 禁止把上游原始报文、SQL、密钥放入 message/details。
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;
    private final transient Map<String, Object> details;

    public BusinessException(ErrorCode code) {
        super(code.defaultMessage());
        this.code = code;
        this.details = Map.of();
    }

    public BusinessException(ErrorCode code, String message) {
        super(message);
        this.code = code;
        this.details = Map.of();
    }

    public BusinessException(ErrorCode code, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = details == null ? Map.of() : details;
    }

    public ErrorCode code() {
        return code;
    }

    public Map<String, Object> details() {
        return details;
    }
}
