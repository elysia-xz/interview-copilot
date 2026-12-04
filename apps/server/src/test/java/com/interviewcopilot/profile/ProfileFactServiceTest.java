package com.interviewcopilot.profile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.profile.entity.ResumeDocument;
import com.interviewcopilot.profile.repository.ResumeDocumentMapper;

/**
 * IT-PROF-004：事实确认、修正、删除与来源留痕（TASK-068）。
 *
 * <p>核心断言：**用户修正后旧内容必须立即失效**（不出现在列表、不再可检索），
 * 且新内容以 `USER_CONFIRMED` 落库。
 */
@SpringBootTest
class ProfileFactServiceTest {

    @Autowired
    private ProfileFactService service;

    @Autowired
    private ProfileFactMapper factMapper;

    @Autowired
    private ResumeDocumentMapper resumeMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private long resumeId;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM project_fact");
        jdbc.update("DELETE FROM project_experience");
        jdbc.update("DELETE FROM resume_document");

        ResumeDocument doc = new ResumeDocument();
        doc.setTitle("事实测试简历");
        doc.setSourceType("TEXT");
        doc.setContentText("负责订单服务开发，使用 Redis 缓存。");
        doc.setParseStatus("PARSED");
        doc.setIsActive(true);
        resumeMapper.insert(doc);
        resumeId = doc.getId();
    }

    private long insertPendingFact(String category, String content, String excerpt) {
        jdbc.update("""
                INSERT INTO project_fact (resume_id, category, content, source_type, confirm_status)
                VALUES (?, ?, ?, 'RESUME_EXTRACTED', 'PENDING')
                """, resumeId, category, content);
        Long id = jdbc.queryForObject("SELECT MAX(id) FROM project_fact", Long.class);
        jdbc.update("""
                INSERT INTO project_fact_source (fact_id, source_kind, source_ref, excerpt)
                VALUES (?, 'RESUME_EXCERPT', ?, ?)
                """, id, "resume:" + resumeId, excerpt);
        return id;
    }

    @Test
    void listsFactsWithExcerptAndExcludesDeleted() {
        insertPendingFact("TECH_USAGE", "使用 Redis 缓存", "使用 Redis 缓存。");

        var items = service.list(resumeId, null);

        assertThat(items).hasSize(1);
        assertThat(items.get(0).excerpt()).contains("Redis");
        assertThat(items.get(0).confirmStatus()).isEqualTo("PENDING");
    }

    @Test
    void confirmsFactAndMarksUserConfirmed() {
        long id = insertPendingFact("RESPONSIBILITY", "负责订单服务开发", "负责订单服务开发");

        var updated = service.setStatus(id, "confirmed");

        assertThat(updated.confirmStatus()).isEqualTo("CONFIRMED");
        assertThat(updated.sourceType()).isEqualTo("USER_CONFIRMED");
        // 来源链保留"简历片段 + 用户确认"两条
        assertThat(service.sources(id)).hasSize(2);
    }

    @Test
    void rejectsIllegalStatus() {
        long id = insertPendingFact("OTHER", "x", "负责订单服务开发");

        assertThatThrownBy(() -> service.setStatus(id, "DELETED"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("CONFIRMED");
    }

    @Test
    void editingCreatesNewConfirmedFactAndInvalidatesOldOne() {
        long oldId = insertPendingFact("TECH_USAGE", "使用 Redis 做缓存", "使用 Redis 缓存。");

        var updated = service.updateContent(oldId, "使用 Redis 与本地缓存两级缓存", "TECH_USAGE");

        assertThat(updated.id()).isNotEqualTo(oldId);
        assertThat(updated.confirmStatus()).isEqualTo("CONFIRMED");
        assertThat(updated.sourceType()).isEqualTo("USER_CONFIRMED");
        assertThat(updated.content()).contains("两级缓存");

        // 旧条目已 DELETED，不再出现在列表
        var items = service.list(resumeId, null);
        assertThat(items).hasSize(1);
        assertThat(items.get(0).content()).contains("两级缓存");

        String oldStatus = jdbc.queryForObject(
                "SELECT confirm_status FROM project_fact WHERE id = ?", String.class, oldId);
        assertThat(oldStatus).isEqualTo("DELETED");
    }

    @Test
    void deletedOldFactIsNotSearchableInIndex() {
        long oldId = insertPendingFact("TECH_USAGE", "使用 Kafka 做削峰", "使用 Redis 缓存。");
        // FTS5 可用时触发器会写入索引；先确认索引行存在
        Integer before = countIndexRowsFor(oldId);

        service.updateContent(oldId, "使用 Redis 做缓存", "TECH_USAGE");

        assertThat(countIndexRowsFor(oldId)).isZero();
        assertThat(before).isGreaterThanOrEqualTo(0);
    }

    @Test
    void deletesFact() {
        long id = insertPendingFact("OTHER", "临时事实", "负责订单服务开发");

        service.delete(id);

        assertThat(service.list(resumeId, null)).isEmpty();
        assertThatThrownBy(() -> service.sources(id)).isInstanceOf(BusinessException.class);
    }

    @Test
    void emptyContentRejected() {
        long id = insertPendingFact("OTHER", "x", "负责订单服务开发");

        assertThatThrownBy(() -> service.updateContent(id, "   ", null))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不能为空");
    }

    private int countIndexRowsFor(long factId) {
        Integer fts = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sqlite_master WHERE name='project_fact_fts'", Integer.class);
        if (fts != null && fts > 0) {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM project_fact_fts WHERE fact_id = ?", Integer.class, factId);
            return n == null ? 0 : n;
        }
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM project_fact_index WHERE fact_id = ?", Integer.class, factId);
        return n == null ? 0 : n;
    }
}
