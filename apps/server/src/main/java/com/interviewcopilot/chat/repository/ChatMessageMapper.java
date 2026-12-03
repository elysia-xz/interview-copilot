package com.interviewcopilot.chat.repository;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.interviewcopilot.chat.entity.ChatMessage;

/**
 * {@code chat_message} 数据访问（TASK-007 建立最小集，TASK-026 补全）。
 *
 * <p>seq 语义：会话内从 1 递增，由 {@link #nextSeq} 在写事务中分配；
 * 表上 {@code UNIQUE(session_id, seq)} 兜底。
 */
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
     * <p>用子查询取"最后 N 条"再升序，避免依赖窗口函数。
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

    /** 更新消息状态（PENDING→STREAMING 等）。 */
    @Update("""
            UPDATE chat_message SET status = #{status} WHERE id = #{id}
            """)
    int updateStatus(@Param("id") long id, @Param("status") String status);

    /**
     * 流结束后的统一回填：内容、推理、状态、用量、时延与错误信息。
     *
     * <p>采用"结束时一次性写入"而不是每个 delta 都 update：
     * SQLite 单写者，逐 delta 写会显著放大写放大与锁竞争。
     */
    @Update("""
            UPDATE chat_message
               SET content = #{content},
                   reasoning_content = #{reasoningContent},
                   status = #{status},
                   prompt_tokens = #{promptTokens},
                   completion_tokens = #{completionTokens},
                   latency_ms = #{latencyMs},
                   error_code = #{errorCode},
                   error_message = #{errorMessage}
             WHERE id = #{id}
            """)
    int updateResult(
            @Param("id") long id,
            @Param("content") String content,
            @Param("reasoningContent") String reasoningContent,
            @Param("status") String status,
            @Param("promptTokens") Integer promptTokens,
            @Param("completionTokens") Integer completionTokens,
            @Param("latencyMs") Integer latencyMs,
            @Param("errorCode") String errorCode,
            @Param("errorMessage") String errorMessage);

    /** 会话内下一个 seq（单写者 + 事务内调用，避免重复）。 */
    @Select("SELECT COALESCE(MAX(seq), 0) + 1 FROM chat_message WHERE session_id = #{sessionId}")
    int nextSeq(@Param("sessionId") long sessionId);

    /** 清空会话消息（保留会话本身）。 */
    @Delete("DELETE FROM chat_message WHERE session_id = #{sessionId}")
    int deleteBySessionId(@Param("sessionId") long sessionId);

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
