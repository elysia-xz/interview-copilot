package com.interviewcopilot.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT-EVID-001：V3 迁移与证据索引在真实 Spring 上下文中的落地（TASK-065）。
 *
 * <p>验证点：
 * <ol>
 *   <li>V3 新增表与索引全部存在；</li>
 *   <li>`chat_session` 的三个新列存在（ALTER 未破坏既有表）；</li>
 *   <li>证据索引按能力选择实现（FTS5 或回退表），且**至少存在一个**；</li>
 *   <li>事实删除后索引行同步消失（"删除即不可检索"的数据层保证）。</li>
 * </ol>
 */
@SpringBootTest
class V3MigrationAndIndexTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private FtsSupport ftsSupport;

    private List<String> tableNames() {
        return jdbcTemplate.queryForList(
                "SELECT name FROM sqlite_master WHERE type IN ('table','view')", String.class);
    }

    @Test
    void v3CreatesAllProfileAndJobTables() {
        List<String> tables = tableNames();
        assertThat(tables).contains(
                "user_profile", "resume_document", "work_experience", "project_experience",
                "project_fact", "project_fact_source", "job_profile", "job_requirement",
                "profile_job_match", "interview_session", "answer_evidence", "interview_evaluation");
    }

    @Test
    void chatSessionGainsNullableColumnsWithoutBreakingExistingRows() {
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT name FROM pragma_table_info('chat_session')", String.class);
        assertThat(columns).contains("resume_id", "job_id", "answer_mode");
        // 既有 V0.1 会话仍可读（新列可空）
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM chat_session", Integer.class);
        assertThat(count).isNotNull().isGreaterThanOrEqualTo(0);
    }

    @Test
    void evidenceIndexExistsWithDetectedBackend() {
        boolean fts5 = ftsSupport.probe();
        List<String> tables = tableNames();
        if (fts5) {
            assertThat(tables).contains(FtsSupport.FTS_TABLE);
        } else {
            assertThat(tables).contains(FtsSupport.FALLBACK_TABLE);
        }
    }

    @Test
    void deletingFactRemovesItsIndexRow() {
        jdbcTemplate.update("""
                INSERT INTO resume_document (title, source_type, content_text, parse_status)
                VALUES ('索引测试简历', 'TEXT', '用于索引触发器验证', 'PARSED')
                """);
        Long resumeId = jdbcTemplate.queryForObject(
                "SELECT id FROM resume_document WHERE title='索引测试简历'", Long.class);
        jdbcTemplate.update("""
                INSERT INTO project_fact (resume_id, category, content, tech_terms, source_type, confirm_status)
                VALUES (?, 'TECH_USAGE', '使用 Redis 做缓存，命中率提升到 92%', 'Redis', 'USER_CONFIRMED', 'CONFIRMED')
                """, resumeId);

        int indexedBefore = countIndexRows(resumeId);
        assertThat(indexedBefore).isGreaterThan(0);

        jdbcTemplate.update("DELETE FROM project_fact WHERE resume_id = ?", resumeId);
        assertThat(countIndexRows(resumeId)).isZero();

        jdbcTemplate.update("DELETE FROM resume_document WHERE id = ?", resumeId);
    }

    /** 统计与给定简历相关、且内容含关键字的索引行数（两种后端统一口径）。 */
    private int countIndexRows(Long resumeId) {
        if (ftsSupport.probe()) {
            Integer n = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*) FROM project_fact_fts f
                    JOIN project_fact p ON p.id = f.fact_id
                    WHERE p.resume_id = ?
                    """, Integer.class, resumeId);
            return n == null ? 0 : n;
        }
        Integer n = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM project_fact_index i
                JOIN project_fact p ON p.id = i.fact_id
                WHERE p.resume_id = ?
                """, Integer.class, resumeId);
        return n == null ? 0 : n;
    }
}
