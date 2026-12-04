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
 * 个人事实的读写（TASK-068）。
 *
 * <p>列表查询**排除** `DELETED`，保证"删除/修正后旧内容立即失效"。
 * 查询全部使用固定 SQL（不用动态 `<script>`：注解里的脚本必须以 `<script>` 开头，
 * 文本块前导换行会导致其被当作普通 SQL，从而出现 "near test: syntax error"）。
 */
@Mapper
public interface ProfileFactMapper {

    /** 列表行（含来源片段）。 */
    record FactRow(
            long id,
            long resumeId,
            Long projectId,
            String projectName,
            String category,
            String content,
            String sourceType,
            String confirmStatus,
            String excerpt,
            String sourceKind) {
    }

    @Select("SELECT COUNT(*) FROM resume_document WHERE id = #{resumeId}")
    int countResume(@Param("resumeId") long resumeId);

    /** 全部未删除事实。 */
    @Select("""
            SELECT f.id, f.resume_id, f.project_id, p.name AS project_name,
                   f.category, f.content, f.source_type, f.confirm_status,
                   (SELECT s.excerpt FROM project_fact_source s
                     WHERE s.fact_id = f.id ORDER BY s.id LIMIT 1) AS excerpt,
                   (SELECT s.source_kind FROM project_fact_source s
                     WHERE s.fact_id = f.id ORDER BY s.id LIMIT 1) AS source_kind
            FROM project_fact f
            LEFT JOIN project_experience p ON p.id = f.project_id
            WHERE f.resume_id = #{resumeId} AND f.confirm_status <> 'DELETED'
            ORDER BY CASE f.confirm_status WHEN 'PENDING' THEN 0 ELSE 1 END, f.category, f.id
            """)
    List<FactRow> listByResume(@Param("resumeId") long resumeId);

    /** 按状态过滤。 */
    @Select("""
            SELECT f.id, f.resume_id, f.project_id, p.name AS project_name,
                   f.category, f.content, f.source_type, f.confirm_status,
                   (SELECT s.excerpt FROM project_fact_source s
                     WHERE s.fact_id = f.id ORDER BY s.id LIMIT 1) AS excerpt,
                   (SELECT s.source_kind FROM project_fact_source s
                     WHERE s.fact_id = f.id ORDER BY s.id LIMIT 1) AS source_kind
            FROM project_fact f
            LEFT JOIN project_experience p ON p.id = f.project_id
            WHERE f.resume_id = #{resumeId} AND f.confirm_status = #{status}
            ORDER BY f.category, f.id
            """)
    List<FactRow> listByResumeAndStatus(@Param("resumeId") long resumeId, @Param("status") String status);

    @Select("""
            SELECT f.id, f.resume_id, f.project_id, p.name AS project_name,
                   f.category, f.content, f.source_type, f.confirm_status,
                   (SELECT s.excerpt FROM project_fact_source s
                     WHERE s.fact_id = f.id ORDER BY s.id LIMIT 1) AS excerpt,
                   (SELECT s.source_kind FROM project_fact_source s
                     WHERE s.fact_id = f.id ORDER BY s.id LIMIT 1) AS source_kind
            FROM project_fact f
            LEFT JOIN project_experience p ON p.id = f.project_id
            WHERE f.id = #{id}
            """)
    FactRow findById(@Param("id") long id);

    @Update("""
            UPDATE project_fact
            SET confirm_status = #{status}, source_type = #{sourceType},
                updated_at = strftime('%Y-%m-%dT%H:%M:%fZ','now')
            WHERE id = #{id}
            """)
    int updateStatus(@Param("id") long id, @Param("status") String status,
                     @Param("sourceType") String sourceType);

    @Insert("""
            INSERT INTO project_fact_source (fact_id, source_kind, source_ref, excerpt)
            VALUES (#{factId}, #{kind}, #{ref}, #{excerpt})
            """)
    int insertSource(@Param("factId") long factId, @Param("kind") String kind,
                     @Param("ref") String ref, @Param("excerpt") String excerpt);

    @Insert("""
            INSERT INTO project_fact
                (resume_id, project_id, category, content, tech_terms, source_type, confirm_status)
            VALUES
                (#{resumeId}, #{projectId}, #{category}, #{content}, NULL, 'USER_CONFIRMED', 'CONFIRMED')
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertUserFactRow(Map<String, Object> row);

    /** 便捷重载：MyBatis 需要 Map 承载自增主键。 */
    default long insertUserFact(long resumeId, Long projectId, String category, String content) {
        Map<String, Object> row = new java.util.HashMap<>();
        row.put("resumeId", resumeId);
        row.put("projectId", projectId);
        row.put("category", category);
        row.put("content", content);
        insertUserFactRow(row);
        Object id = row.get("id");
        return id instanceof Number number ? number.longValue() : 0L;
    }

    @Delete("DELETE FROM project_fact WHERE id = #{id}")
    int deleteById(@Param("id") long id);

    @Select("""
            SELECT source_kind || '|' || COALESCE(source_ref,'') || '|' || COALESCE(excerpt,'')
            FROM project_fact_source WHERE fact_id = #{factId} ORDER BY id
            """)
    List<String> listSourceLines(@Param("factId") long factId);
}
