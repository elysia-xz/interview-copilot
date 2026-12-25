package com.interviewcopilot.evidence;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** {@code answer_evidence} 读写（TASK-078）。 */
@Mapper
public interface AnswerEvidenceMapper {

    record Row(
            long id,
            long assistantMessageId,
            Long factId,
            String supportLevel,
            String reason,
            String claimExcerpt,
            String createdAt) {
    }

    @Select("""
            SELECT id, assistant_message_id, fact_id, support_level, reason, claim_excerpt, created_at
            FROM answer_evidence
            WHERE assistant_message_id = #{assistantMessageId}
            ORDER BY id
            """)
    List<Row> listByAssistantMessage(@Param("assistantMessageId") long assistantMessageId);

    @Delete("DELETE FROM answer_evidence WHERE assistant_message_id = #{assistantMessageId}")
    int deleteByAssistantMessage(@Param("assistantMessageId") long assistantMessageId);

    @Insert("""
            INSERT INTO answer_evidence
                (assistant_message_id, fact_id, support_level, reason, claim_excerpt)
            VALUES
                (#{assistantMessageId}, #{factId}, #{supportLevel}, #{reason}, #{claimExcerpt})
            """)
    int insert(
            @Param("assistantMessageId") long assistantMessageId,
            @Param("factId") Long factId,
            @Param("supportLevel") String supportLevel,
            @Param("reason") String reason,
            @Param("claimExcerpt") String claimExcerpt);
}
