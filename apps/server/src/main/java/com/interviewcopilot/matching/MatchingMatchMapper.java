package com.interviewcopilot.matching;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 匹配结果持久化（TASK-074）。
 *
 * <p>写入采用"按 (resume, job) 全量替换"：重算结果必须与当前事实/要求一致，
 * 不能残留旧行（例如已删除的要求或已失效的证据）。替换由 {@link MatchResultWriter}
 * 在单个短事务内完成（ADR-009：Hikari 单连接，不在外层长事务中持锁）。
 */
@Mapper
public interface MatchingMatchMapper {

    /** 读取持久化结果（已过滤后来被拒绝/删除的要求；按类别与排序返回）。 */
    record MatchRow(
            long id,
            long requirementId,
            String category,
            String skill,
            String level,
            String evidenceHint,
            String status,
            String factIds,
            Double evidenceScore,
            String gapQuestion,
            String updatedAt) {
    }

    @Select("""
            SELECT m.id, m.requirement_id, r.category, r.skill, r.level, r.evidence_hint,
                   m.status, m.fact_ids, m.evidence_score, m.gap_question, m.updated_at
            FROM profile_job_match m
            JOIN job_requirement r ON r.id = m.requirement_id
            WHERE m.resume_id = #{resumeId} AND m.job_id = #{jobId}
              AND r.confirm_status NOT IN ('REJECTED','DELETED')
            ORDER BY CASE r.category
                       WHEN 'MUST' THEN 0 WHEN 'NICE' THEN 1 WHEN 'EXPERIENCE' THEN 2
                       WHEN 'DOMAIN' THEN 3 ELSE 4 END,
                     r.sort_order, r.id
            """)
    List<MatchRow> listByPair(@Param("resumeId") long resumeId, @Param("jobId") long jobId);

    @Delete("DELETE FROM profile_job_match WHERE resume_id = #{resumeId} AND job_id = #{jobId}")
    int deleteByPair(@Param("resumeId") long resumeId, @Param("jobId") long jobId);

    @Insert("""
            INSERT INTO profile_job_match
                (resume_id, job_id, requirement_id, status, fact_ids, evidence_score, gap_question)
            VALUES
                (#{resumeId}, #{jobId}, #{requirementId}, #{status},
                 #{factIds,jdbcType=VARCHAR}, #{evidenceScore,jdbcType=REAL},
                 #{gapQuestion,jdbcType=VARCHAR})
            """)
    int insert(
            @Param("resumeId") long resumeId,
            @Param("jobId") long jobId,
            @Param("requirementId") long requirementId,
            @Param("status") String status,
            @Param("factIds") String factIds,
            @Param("evidenceScore") Double evidenceScore,
            @Param("gapQuestion") String gapQuestion);
}
