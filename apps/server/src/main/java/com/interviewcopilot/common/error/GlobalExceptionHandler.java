package com.interviewcopilot.common.error;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;

import com.interviewcopilot.common.api.ApiError;
import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.common.logging.TraceIdFilter;

/**
 * 全局异常处理：把业务异常/校验异常/未捕获异常统一转换为失败信封（API.md §3.3）。
 *
 * <p>响应不含异常堆栈、SQL、上游原始报文；完整异常写入服务端日志并带 traceId。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusiness(BusinessException ex) {
        ApiError error = new ApiError(ex.code().name(), ex.getMessage(), ex.details());
        log.warn("business error code={} traceId={}", ex.code(), currentTraceId());
        return ResponseEntity.status(ex.code().httpStatus()).body(ApiResponse.fail(error, currentTraceId()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<Void>> handleValidation(MethodArgumentNotValidException ex) {
        List<Map<String, Object>> fields = new ArrayList<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            fields.add(Map.of(
                    "field", fieldError.getField(),
                    "message", fieldError.getDefaultMessage() == null
                            ? "参数不合法"
                            : fieldError.getDefaultMessage()));
        }
        ApiError error = new ApiError(
                ErrorCode.COMMON_VALIDATION_FAILED.name(),
                ErrorCode.COMMON_VALIDATION_FAILED.defaultMessage(),
                Map.of("fields", fields));
        log.warn("validation failed fields={} traceId={}", fields, currentTraceId());
        return ResponseEntity.status(ErrorCode.COMMON_VALIDATION_FAILED.httpStatus())
                .body(ApiResponse.fail(error, currentTraceId()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, IllegalArgumentException.class})
    public ResponseEntity<ApiResponse<Void>> handleBadRequest(Exception ex) {
        ApiError error = ApiError.of(
                ErrorCode.COMMON_VALIDATION_FAILED.name(),
                "请求体格式不正确");
        log.warn("bad request traceId={} reason={}", currentTraceId(), ex.getClass().getSimpleName());
        return ResponseEntity.status(ErrorCode.COMMON_VALIDATION_FAILED.httpStatus())
                .body(ApiResponse.fail(error, currentTraceId()));
    }

    /**
     * 上传超过 {@code spring.servlet.multipart.max-file-size} 时的映射（TASK-066，S4）。
     *
     * <p>防御点：Spring 在进入 Controller 之前就抛出该异常，若没有专门映射会落到
     * {@code handleUnexpected} 变成 500 —— 用户只会看到"内部错误"，无法知道是文件太大。
     */
    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleUploadTooLarge(
            org.springframework.web.multipart.MaxUploadSizeExceededException ex) {
        log.warn("upload too large traceId={}", currentTraceId());
        ApiError error = ApiError.of(
                ErrorCode.DOC_TOO_LARGE.name(), "文件超出大小限制（上限 5 MB），请压缩或粘贴关键内容");
        return ResponseEntity.status(ErrorCode.DOC_TOO_LARGE.httpStatus())
                .body(ApiResponse.fail(error, currentTraceId()));
    }

    /** multipart 请求缺少文件部分（例如表单字段名不是 file）。 */
    @ExceptionHandler({org.springframework.web.multipart.MultipartException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class})
    public ResponseEntity<ApiResponse<Void>> handleMultipart(Exception ex) {
        log.warn("multipart request invalid: {} traceId={}", ex.getClass().getSimpleName(), currentTraceId());
        ApiError error = ApiError.of(ErrorCode.COMMON_VALIDATION_FAILED.name(), "请选择要上传的文件");
        return ResponseEntity.status(ErrorCode.COMMON_VALIDATION_FAILED.httpStatus())
                .body(ApiResponse.fail(error, currentTraceId()));
    }
    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoHandlerFoundException ex) {
        ApiError error = ApiError.of(ErrorCode.COMMON_NOT_FOUND.name(), ErrorCode.COMMON_NOT_FOUND.defaultMessage());
        return ResponseEntity.status(ErrorCode.COMMON_NOT_FOUND.httpStatus())
                .body(ApiResponse.fail(error, currentTraceId()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpected(Exception ex) {
        String traceId = currentTraceId();
        // 服务端记录完整异常栈（含 traceId），响应只给稳定错误码
        log.error("unexpected error traceId={}", traceId, ex);
        ApiError error = ApiError.of(
                ErrorCode.COMMON_INTERNAL_ERROR.name(),
                ErrorCode.COMMON_INTERNAL_ERROR.defaultMessage());
        return ResponseEntity.status(ErrorCode.COMMON_INTERNAL_ERROR.httpStatus())
                .body(ApiResponse.fail(error, traceId));
    }

    private static String currentTraceId() {
        return MDC.get(TraceIdFilter.TRACE_ID_MDC_KEY);
    }
}
