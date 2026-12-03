package com.interviewcopilot.chat.repository;

import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.interviewcopilot.chat.entity.ChatMessage;

/** {@code chat_message} 最小数据访问（完整 CRUD 在 TASK-026 扩展）。 */
@Mapper
public interface ChatMessageMapper {

    @Select("SELECT * FROM chat_message WHERE id = #{id}")
    ChatMessage findById(@Param("id") long id);

    @Select("SELECT * FROM chat_message WHERE session_id = #{sessionId} ORDER BY seq")
    List<ChatMessage> listBySessionId(@Param("sessionId") long sessionId);

    @Select("SELECT * FROM chat_message WHERE session_id = #{sessionId} AND seq > #{afterSeq} ORDER BY seq")
    List<ChatMessage> listAfterSeq(@Param("sessionId") long sessionId, @Param("afterSeq") int afterSeq);

    @Select("SELECT COUNT(*) FROM chat_message WHERE session_id = #{sessionId}")
    int countBySessionId(@Param("sessionId") long sessionId);

    /**
     * 取会话最近 N 条 {@code COMPLETED} 消息（按 seq 升序返回，供上下文装配）。
     *
     * <p>用子查询取"最后 N 条"再升序，避免 SQLite 不支持窗口函数的场景。
     */
    @Select("""
            SELECT * FROM (
                SELECT * FROM chat_message
                 WHERE session_id = #{sessionId} AND status = 'COMPLETED'
                 ORDER BY seq DESC
                 LIMIT #{limit}
            ) ORDER BY seq ASC
            """)
    List<ChatMessage> listRecentCompleted(@Param("sessionId") long sessionId, @Param("limit") int limit);

    @Insert("""
            INSERT INTO chat_message
                (session_id, seq, role, content, reasoning_content, status,
                 provider_id, model_key, prompt_tokens, completion_tokens, latency_ms,
                 error_code, error_message, created_at)
            VALUES
                (#{sessionId},
                 #{seq},
                 #{role},
                 COALESCE(#{content}, ''),
                 #{reasoningContent},
                 COALESCE(#{status}, 'COMPLETED'),
                 #{providerId},
                 #{modelKey},
                 #{promptTokens},
                 #{completionTokens},
                 #{latencyMs},
                 #{errorCode},
                 #{errorMessage},
                 COALESCE(#{createdAt}, strftime('%Y-%m-%dT%H:%M:%fZ','now')))
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(ChatMessage message);
}
