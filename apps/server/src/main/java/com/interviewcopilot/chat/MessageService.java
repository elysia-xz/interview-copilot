package com.interviewcopilot.chat;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.interviewcopilot.chat.dto.MessageResponse;
import com.interviewcopilot.chat.entity.ChatMessage;
import com.interviewcopilot.chat.repository.ChatMessageMapper;
import com.interviewcopilot.chat.repository.ChatSessionMapper;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.common.error.ErrorCode;

/**
 * 消息服务（TASK-026，API.md §5.7）。
 *
 * <p>seq 分配：事务内 {@code SELECT COALESCE(MAX(seq),0)+1}。
 * SQLite 单写者 + 连接池 max=1 保证串行，因此不会产生重复 seq
 * （表上仍有 {@code UNIQUE(session_id, seq)} 兜底）。
 */
@Service
public class MessageService {

    private static final Logger log = LoggerFactory.getLogger(MessageService.class);

    private final ChatMessageMapper messageMapper;
    private final ChatSessionMapper sessionMapper;
    private final SessionService sessionService;

    public MessageService(
            ChatMessageMapper messageMapper,
            ChatSessionMapper sessionMapper,
            SessionService sessionService) {
        this.messageMapper = messageMapper;
        this.sessionMapper = sessionMapper;
        this.sessionService = sessionService;
    }

    /** 消息列表（API.md §5.7.1）：按 seq 升序，支持 {@code afterSeq} 增量。 */
    public List<MessageResponse> list(long sessionId, Integer afterSeq) {
        sessionService.requireSession(sessionId);
        if (afterSeq != null && afterSeq < 0) {
            throw validation("afterSeq", "afterSeq 不能为负数");
        }
        List<ChatMessage> rows = afterSeq == null
                ? messageMapper.listBySessionId(sessionId)
                : messageMapper.listAfterSeq(sessionId, afterSeq);
        return rows.stream().map(MessageService::toResponse).toList();
    }

    /** 清空消息（API.md §5.7.2）：同时归零计数并清空 last_message_at。 */
    @Transactional
    public int clear(long sessionId) {
        sessionService.requireSession(sessionId);
        int deleted = messageMapper.deleteBySessionId(sessionId);
        sessionMapper.refreshCounters(sessionId);
        log.info("chat messages cleared (count={})", deleted);
        return deleted;
    }

    /**
     * 追加一条消息（供 TASK-027 SSE 使用，本任务用于测试与内部调用）。
     *
     * @return 新建消息的 seq
     */
    @Transactional
    public int append(long sessionId, String role, String content, String status) {
        sessionService.requireSession(sessionId);
        int seq = messageMapper.nextSeq(sessionId);

        ChatMessage message = new ChatMessage();
        message.setSessionId(sessionId);
        message.setSeq(seq);
        message.setRole(role);
        message.setContent(content == null ? "" : content);
        message.setStatus(status == null ? "COMPLETED" : status);
        messageMapper.insert(message);
        sessionMapper.refreshCounters(sessionId);
        return seq;
    }

    static MessageResponse toResponse(ChatMessage message) {
        return new MessageResponse(
                message.getId(),
                message.getSessionId() == null ? 0L : message.getSessionId(),
                message.getSeq() == null ? 0 : message.getSeq(),
                message.getRole(),
                message.getContent(),
                message.getReasoningContent(),
                message.getStatus(),
                message.getProviderId(),
                message.getModelKey(),
                message.getPromptTokens(),
                message.getCompletionTokens(),
                message.getLatencyMs(),
                message.getErrorCode(),
                message.getErrorMessage(),
                message.getCreatedAt());
    }

    private static BusinessException validation(String field, String message) {
        return new BusinessException(ErrorCode.COMMON_VALIDATION_FAILED, "参数校验失败",
                Map.of("fields", List.of(Map.of("field", field, "message", message))));
    }
}
