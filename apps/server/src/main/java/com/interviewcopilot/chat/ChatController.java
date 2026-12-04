package com.interviewcopilot.chat;

import java.util.List;
import java.util.Map;

import org.slf4j.MDC;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.chat.dto.ChatCompletionRequest;
import com.interviewcopilot.chat.dto.MessageResponse;
import com.interviewcopilot.chat.dto.SessionCreateRequest;
import com.interviewcopilot.chat.dto.SessionResponse;
import com.interviewcopilot.chat.dto.SessionUpdateRequest;
import com.interviewcopilot.common.api.ApiError;
import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.common.api.PageResult;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.logging.TraceIdFilter;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/**
 * 会话与消息端点（API.md §5.6、§5.7）。
 *
 * <p>路径只写到 {@code /chat/...}；{@code /api/v1} 由 context-path 提供。
 */
@RestController
@RequestMapping("/chat")
public class ChatController {

    private final SessionService sessionService;
    private final MessageService messageService;
    private final ChatService chatService;
    private final ObjectMapper objectMapper;

    public ChatController(
            SessionService sessionService, MessageService messageService,
            ChatService chatService, ObjectMapper objectMapper) {
        this.sessionService = sessionService;
        this.messageService = messageService;
        this.chatService = chatService;
        this.objectMapper = objectMapper;
    }

    /**
     * 5.8：问答。{@code stream=true} 返回 SSE（text/event-stream）；{@code false} 返回普通 JSON。
     *
     * <p>用 {@link ResponseEntity} 而非固定返回类型，因为两种形态的 content-type 不同。
     */
    @PostMapping("/completions")
    public void completions(
            @Valid @RequestBody ChatCompletionRequest request, HttpServletResponse response)
            throws java.io.IOException {

        // 可预期错误必须在写出 SSE 响应头之前抛出，否则无法再被映射为标准 JSON 错误体
        try {
            chatService.preflight(request);
        } catch (BusinessException error) {
            // TASK-065：SSE 客户端只发 `Accept: text/event-stream`，若交给 @ExceptionHandler
            // 返回 application/json，Spring 会因内容协商失败抛 HttpMediaTypeNotAcceptable，
            // 最终退化成容器级 500 + 空响应体——前端只能显示 "COMMON_INTERNAL_ERROR / HTTP 500"，
            // 用户完全看不到真正原因（例如"该供应商尚未配置 API Key"）。
            // 这里直接写 JSON 错误信封，绕开内容协商，保证状态码与错误码准确送达。
            writeError(response, error);
            return;
        }

        if (!request.streamOrDefault()) {
            MessageResponse message = chatService.complete(request);
            byte[] payload = objectMapper.writeValueAsBytes(ApiResponse.ok(Map.of("message", message)));
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType("application/json;charset=UTF-8");
            response.setContentLength(payload.length);
            response.getOutputStream().write(payload);
            response.flushBuffer();
            return;
        }

        // 直接写响应流：SSE 需要精确控制头部与逐步 flush，用 HttpServletResponse 最直接
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("X-Accel-Buffering", "no");
        response.flushBuffer();
        chatService.stream(request, response.getOutputStream());
    }

    /** 5.8.3：取消进行中的请求。 */
    @PostMapping("/requests/{requestId}/cancel")
    public ApiResponse<Map<String, Object>> cancel(@PathVariable("requestId") String requestId) {
        boolean cancelled = chatService.cancel(requestId);
        return ApiResponse.ok(Map.of("requestId", requestId, "cancelled", cancelled));
    }

    // ---- 会话 ----

    @PostMapping("/sessions")
    public ApiResponse<SessionResponse> create(@Valid @RequestBody(required = false) SessionCreateRequest request) {
        return ApiResponse.ok(sessionService.create(request));
    }

    @GetMapping("/sessions")
    public ApiResponse<PageResult<SessionResponse>> list(
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "size", defaultValue = "20") int size,
            @RequestParam(name = "keyword", required = false) String keyword,
            @RequestParam(name = "archived", required = false) Boolean archived) {
        return ApiResponse.ok(sessionService.list(page, size, keyword, archived));
    }

    @GetMapping("/sessions/{id}")
    public ApiResponse<SessionResponse> get(@PathVariable("id") long id) {
        return ApiResponse.ok(sessionService.get(id));
    }

    @PatchMapping("/sessions/{id}")
    public ApiResponse<SessionResponse> patch(
            @PathVariable("id") long id, @Valid @RequestBody(required = false) SessionUpdateRequest request) {
        return ApiResponse.ok(sessionService.update(id, request));
    }

    @DeleteMapping("/sessions/{id}")
    public ApiResponse<Map<String, Object>> delete(@PathVariable("id") long id) {
        sessionService.delete(id);
        return ApiResponse.ok(Map.of("id", id, "deleted", true));
    }

    // ---- 消息 ----

    @GetMapping("/sessions/{id}/messages")
    public ApiResponse<Map<String, List<MessageResponse>>> messages(
            @PathVariable("id") long id,
            @RequestParam(name = "afterSeq", required = false) Integer afterSeq) {
        return ApiResponse.ok(Map.of("items", messageService.list(id, afterSeq)));
    }

    @DeleteMapping("/sessions/{id}/messages")
    public ApiResponse<Map<String, Object>> clearMessages(@PathVariable("id") long id) {
        int deleted = messageService.clear(id);
        return ApiResponse.ok(Map.of("sessionId", id, "deletedCount", deleted));
    }

    /**
     * 直接把业务错误写成 JSON 错误信封（不经过内容协商）。
     *
     * <p>仅用于 SSE 端点：调用时响应头尚未提交，因此可以自由设置状态码与 Content-Type。
     */
    private void writeError(HttpServletResponse response, BusinessException error)
            throws java.io.IOException {
        ApiError body = new ApiError(error.code().name(), error.getMessage(), error.details());
        byte[] payload = objectMapper.writeValueAsBytes(ApiResponse.fail(body, currentTraceId()));
        response.reset();
        response.setStatus(error.code().httpStatus());
        response.setContentType("application/json;charset=UTF-8");
        response.setContentLength(payload.length);
        response.getOutputStream().write(payload);
        response.flushBuffer();
    }

    /** 与 {@code GlobalExceptionHandler} 使用同一来源的 traceId，便于日志关联。 */
    private static String currentTraceId() {
        String traceId = MDC.get(TraceIdFilter.TRACE_ID_MDC_KEY);
        return traceId == null ? "" : traceId;
    }
}
