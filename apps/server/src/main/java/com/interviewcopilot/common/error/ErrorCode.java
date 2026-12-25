package com.interviewcopilot.common.error;

import org.springframework.http.HttpStatus;

/**
 * 稳定错误码枚举，**逐项**对应设计基线 §7.4 / API.md §3.1（共 22 项）。
 *
 * <p>禁止随意新增；新增必须先更新基线并在 API.md 登记。
 */
public enum ErrorCode {

    OK(HttpStatus.OK, "成功"),

    COMMON_INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "内部错误"),
    COMMON_VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "参数校验失败"),
    COMMON_NOT_FOUND(HttpStatus.NOT_FOUND, "请求的资源不存在"),
    COMMON_CONFLICT(HttpStatus.CONFLICT, "资源冲突或重复请求"),
    COMMON_DB_BUSY(HttpStatus.SERVICE_UNAVAILABLE, "数据库繁忙，请稍后重试"),

    SECURITY_UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "未授权的访问"),
    SECURITY_FORBIDDEN(HttpStatus.FORBIDDEN, "访问被拒绝"),

    AI_PROVIDER_NOT_FOUND(HttpStatus.NOT_FOUND, "AI 供应商不存在"),
    AI_PROVIDER_DISABLED(HttpStatus.CONFLICT, "AI 供应商或模型已禁用"),
    AI_PROVIDER_AUTH_FAILED(HttpStatus.BAD_GATEWAY, "AI 供应商鉴权失败"),
    AI_PROVIDER_RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "AI 供应商限流"),
    AI_PROVIDER_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "AI 供应商响应超时"),
    AI_PROVIDER_CONNECT_FAILED(HttpStatus.BAD_GATEWAY, "AI 供应商连接失败"),
    AI_PROVIDER_BAD_RESPONSE(HttpStatus.BAD_GATEWAY, "AI 供应商响应异常"),
    AI_PROVIDER_CONTEXT_TOO_LONG(HttpStatus.PAYLOAD_TOO_LARGE, "上下文超出模型上限"),
    AI_STREAM_INTERRUPTED(HttpStatus.BAD_GATEWAY, "AI 流式响应中断"),
    /** 内部状态码，不通过普通 HTTP 响应返回前端。 */
    AI_CANCELLED(499, "已取消"),

    CONFIG_KEY_UNAVAILABLE(HttpStatus.CONFLICT, "未配置可用的密钥"),
    CONFIG_CREDENTIAL_WRITE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "密钥写入失败"),
    CONFIG_CREDENTIAL_DELETE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "密钥删除失败"),

    /** 启动期错误：应用拒绝启动，通常不产生 HTTP 响应。 */
    // ---- V0.2 个人资料 / 岗位 / 面试（ADR-021/023）----
    DOC_UNSUPPORTED_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "不支持的文件类型"),
    DOC_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "文件超出大小限制"),
    PROFILE_RESUME_NOT_FOUND(HttpStatus.NOT_FOUND, "简历不存在"),
    PROFILE_PARSE_FAILED(HttpStatus.UNPROCESSABLE_ENTITY, "文档解析失败"),
    JOB_NOT_FOUND(HttpStatus.NOT_FOUND, "岗位不存在"),
    MATCH_NOT_READY(HttpStatus.NOT_FOUND, "匹配结果尚未生成"),
    INTERVIEW_SESSION_CLOSED(HttpStatus.CONFLICT, "面试会话已结束"),

    DB_MIGRATION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "数据库迁移失败");

    private final int httpStatus;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.httpStatus = status.value();
        this.defaultMessage = defaultMessage;
    }

    ErrorCode(int httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public int httpStatus() {
        return httpStatus;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
