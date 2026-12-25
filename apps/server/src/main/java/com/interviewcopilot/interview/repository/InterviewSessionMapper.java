package com.interviewcopilot.interview.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.interviewcopilot.interview.entity.InterviewSession;

/** {@code interview_session} 数据访问（TASK-081）。 */
@Mapper
public interface InterviewSessionMapper {

    @Select("SELECT * FROM interview_session WHERE id = #{id}")
    InterviewSession findById(@Param("id") long id);

    @Select("SELECT * FROM interview_session WHERE session_id = #{sessionId}")
    InterviewSession findBySessionId(@Param("sessionId") long sessionId);

    @Insert("""
            INSERT INTO interview_session
                (session_id, resume_id, job_id, mode, answer_mode, difficulty, planned_turns,
                 status, user_role, ai_persona, transcript_retention, voice_enabled, stt_provider_id)
            VALUES
                (#{sessionId},
                 #{resumeId},
                 #{jobId},
                 #{mode},
                 #{answerMode},
                 #{difficulty},
                 #{plannedTurns},
                 COALESCE(#{status}, 'ACTIVE'),
                 #{userRole},
                 #{aiPersona},
                 COALESCE(#{transcriptRetention}, 'DISCARD'),
                 COALESCE(#{voiceEnabled}, 0),
                 #{sttProviderId})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(InterviewSession session);

    /**
     * 结束进行中的面试。`WHERE status='ACTIVE'` 保证并发/重复结束不会覆盖已结束记录；
     * 返回 0 表示已结束（或不存在）。
     */
    @Update("""
            UPDATE interview_session
               SET status = 'FINISHED',
                   ended_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
             WHERE id = #{id} AND status = 'ACTIVE'
            """)
    int finishActive(@Param("id") long id);
}
