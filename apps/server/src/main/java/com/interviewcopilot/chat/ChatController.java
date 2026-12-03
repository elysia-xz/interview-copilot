package com.interviewcopilot.chat;

import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.interviewcopilot.chat.dto.MessageResponse;
import com.interviewcopilot.chat.dto.SessionCreateRequest;
import com.interviewcopilot.chat.dto.SessionResponse;
import com.interviewcopilot.chat.dto.SessionUpdateRequest;
import com.interviewcopilot.common.api.ApiResponse;
import com.interviewcopilot.common.api.PageResult;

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

    public ChatController(SessionService sessionService, MessageService messageService) {
        this.sessionService = sessionService;
        this.messageService = messageService;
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
}
