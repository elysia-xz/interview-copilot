package com.interviewcopilot.ai.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.interviewcopilot.ai.entity.AiCallLog;

/** {@code ai_call_log} 最小数据访问（不存提示词/回答内容，隐私友好）。 */
@Mapper
public interface AiCallLogMapper {

    @Select("SELECT * FROM ai_call_log WHERE id = #{id}")
    AiCallLog findById(@Param("id") long id);

    @Select("SELECT * FROM ai_call_log WHERE request_id = #{requestId}")
    AiCallLog findByRequestId(@Param("requestId") String requestId);

    @Select("SELECT COUNT(*) FROM ai_call_log")
    int count();

    @Insert("""
            INSERT INTO ai_call_log
                (request_id, session_id, message_id, provider_code, model_key, status,
                 http_status, error_code, prompt_tokens, completion_tokens, total_tokens,
                 usage_estimated, latency_ms, created_at)
            VALUES
                (#{requestId}, #{sessionId}, #{messageId}, #{providerCode}, #{modelKey}, #{status},
                 #{httpStatus}, #{errorCode}, #{promptTokens}, #{completionTokens}, #{totalTokens},
                 COALESCE(#{usageEstimated}, 0), #{latencyMs},
                 COALESCE(#{createdAt}, strftime('%Y-%m-%dT%H:%M:%fZ','now')))
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(AiCallLog log);
}
