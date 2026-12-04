package com.interviewcopilot.profile;

import java.util.List;
import java.util.Map;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 简历抽取结果的写入/清理（TASK-067）。
 *
 * <p>删除条件里始终带 `source_type='RESUME_EXTRACTED'` 或 `confirm_status='PENDING'`，
 * 这是"重新抽取不得覆盖用户已确认内容"的 SQL 层保证（不依赖调用方自觉）。
 */
@Mapper
public interface ProfileWriteMapper {

    @Insert("""
            INSERT INTO work_experience (resume_id, company, position, start_date, description)
            VALUES (#{resumeId}, #{company}, #{position}, #{startDate}, #{description})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertWork(Map<String, Object> row);

    @Insert("""
            INSERT INTO project_experience (resume_id, name, role, period, tech_stack, background)
            VALUES (#{resumeId}, #{name}, #{role}, #{period}, #{techStack}, #{description})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertProject(Map<String, Object> row);

    @Insert("""
            INSERT INTO project_fact
                (resume_id, project_id, category, content, tech_terms, source_type, confirm_status)
            VALUES
                (#{resumeId}, #{projectId}, #{category}, #{content}, #{techTerms}, #{sourceType}, #{confirmStatus})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertFact(Map<String, Object> row);

    @Insert("""
            INSERT INTO project_fact_source (fact_id, source_kind, source_ref, excerpt)
            VALUES (#{factId}, #{sourceKind}, #{sourceRef}, #{excerpt})
            """)
    int insertFactSource(Map<String, Object> row);

    // ---- 清理（只动抽取产物）----

    @Delete("""
            DELETE FROM project_fact
            WHERE resume_id = #{resumeId}
              AND (source_type = 'RESUME_EXTRACTED' OR confirm_status = 'PENDING')
            """)
    int deleteExtractedFacts(@Param("resumeId") long resumeId);

    /**
     * 删除抽取产生的项目，但**保留仍被用户确认事实引用的项目**。
     *
     * <p>原因：`project_fact.project_id` 是 `ON DELETE CASCADE`，若直接删项目会把
     * 用户已确认的事实一起级联删掉（重新抽取静默覆盖用户内容）。
     */
    @Delete("""
            DELETE FROM project_experience
            WHERE resume_id = #{resumeId}
              AND id NOT IN (
                  SELECT DISTINCT project_id FROM project_fact
                  WHERE resume_id = #{resumeId}
                    AND project_id IS NOT NULL
                    AND confirm_status = 'CONFIRMED'
              )
            """)
    int deleteExtractedProjects(@Param("resumeId") long resumeId);

    @Delete("DELETE FROM work_experience WHERE resume_id = #{resumeId}")
    int deleteExtractedWorks(@Param("resumeId") long resumeId);

    @Select("""
            SELECT COUNT(*) FROM project_fact
            WHERE resume_id = #{resumeId}
              AND (source_type = 'RESUME_EXTRACTED' OR confirm_status = 'PENDING')
            """)
    int countExtractedArtifacts(@Param("resumeId") long resumeId);

    @Select("SELECT COUNT(*) FROM work_experience WHERE resume_id = #{resumeId}")
    int countWorks(@Param("resumeId") long resumeId);

    @Select("SELECT COUNT(*) FROM project_experience WHERE resume_id = #{resumeId}")
    int countProjects(@Param("resumeId") long resumeId);

    @Select("""
            SELECT COUNT(*) FROM project_fact_source s
            JOIN project_fact f ON f.id = s.fact_id
            WHERE f.resume_id = #{resumeId}
            """)
    int countFactSources(@Param("resumeId") long resumeId);

    @Select("SELECT content FROM project_fact WHERE resume_id = #{resumeId} ORDER BY id")
    List<String> listFactContents(@Param("resumeId") long resumeId);

    // ---- 简历解析状态（只记状态与可读原因，不记内容）----

    @Update("""
            UPDATE resume_document
            SET parse_status = 'PARSED', parse_error = NULL,
                updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
            WHERE id = #{resumeId}
            """)
    int markParsed(@Param("resumeId") long resumeId);

    @Update("""
            UPDATE resume_document
            SET parse_status = 'FAILED', parse_error = #{reason},
                updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
            WHERE id = #{resumeId}
            """)
    int markParseFailed(@Param("resumeId") long resumeId, @Param("reason") String reason);
}
