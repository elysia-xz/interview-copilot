package com.interviewcopilot.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import com.interviewcopilot.ai.TokenEstimator;
import com.interviewcopilot.common.error.BusinessException;
import com.interviewcopilot.job.JobService;

/**
 * IT-EVID-002：证据检索（TASK-076）。
 *
 * <p>覆盖：合法证据过滤（resume/状态/来源）、FTS5 与回退索引、删除/修正即失效、
 * TopK 与 35% 预算裁剪（至少 3 条）、空证据降级、岗位要求装配、1k 事实性能，
 * 以及"SQL 不读取 resume_document.content_text"的直接断言。
 */
@SpringBootTest
class EvidenceRetrievalServiceTest {

    @Autowired
    private EvidenceRetrievalService service;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JobService jobService;

    @BeforeEach
    void clean() {
        jdbcTemplate.update("DELETE FROM profile_job_match");
        jdbcTemplate.update("DELETE FROM project_fact");
        jdbcTemplate.update("DELETE FROM project_experience");
        jdbcTemplate.update("DELETE FROM work_experience");
        jdbcTemplate.update("DELETE FROM resume_document");
        jdbcTemplate.update("DELETE FROM job_requirement");
        jdbcTemplate.update("DELETE FROM job_profile");
    }

    private long insertResume(String contentText) {
        jdbcTemplate.update("""
                INSERT INTO resume_document (title, source_type, content_text)
                VALUES ('证据测试简历', 'TEXT', ?)
                """, contentText);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM resume_document ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long insertFact(
            long resumeId, String content, String techTerms, String sourceType, String confirmStatus) {
        jdbcTemplate.update("""
                INSERT INTO project_fact (resume_id, category, content, tech_terms, source_type, confirm_status)
                VALUES (?, 'TECH_USAGE', ?, ?, ?, ?)
                """, resumeId, content, techTerms, sourceType, confirmStatus);
        return jdbcTemplate.queryForObject(
                "SELECT id FROM project_fact WHERE resume_id = ? AND content = ?",
                Long.class, resumeId, content);
    }

    private JobService.JobDetail createJob() {
        return jobService.create(new JobService.JobCommand(
                "证据测试岗位", "某公司", "岗位要求：Redis、Kafka、Go", null, null, null,
                List.of(
                        new JobService.RequirementCommand("MUST", "Redis", null, null),
                        new JobService.RequirementCommand("NICE", "Kafka", null, null),
                        new JobService.RequirementCommand("EXPERIENCE", "Go", null, null))));
    }

    private long requirementId(JobService.JobDetail job, String skill) {
        return job.requirements().stream()
                .filter(requirement -> skill.equals(requirement.getSkill()))
                .findFirst().orElseThrow().getId();
    }

    @Test
    void retrievesOnlyEligibleFactsAndActiveRequirements() {
        long resumeId = insertResume("RESUME-FULL-TEXT-SECRET-不应进入证据");
        JobService.JobDetail job = createJob();
        long jobId = job.job().getId();
        jdbcTemplate.update("UPDATE job_requirement SET confirm_status='REJECTED' WHERE id = ?",
                requirementId(job, "Kafka"));
        jdbcTemplate.update("UPDATE job_requirement SET confirm_status='DELETED' WHERE id = ?",
                requirementId(job, "Go"));

        long confirmed = insertFact(resumeId,
                "负责支付系统缓存重构，使用 Redis 分布式锁", "Redis", "USER_CONFIRMED", "CONFIRMED");
        long pending = insertFact(resumeId,
                "使用 Redis 做订单缓存", "Redis", "RESUME_EXTRACTED", "PENDING");
        insertFact(resumeId, "使用 Redis 做旧系统", "Redis", "RESUME_EXTRACTED", "REJECTED");
        insertFact(resumeId, "使用 Redis 做旧系统二", "Redis", "RESUME_EXTRACTED", "DELETED");
        insertFact(resumeId, "AI 推断：使用 Redis", "Redis", "AI_INFERRED", "CONFIRMED");
        insertFact(resumeId, "通用知识：Redis 是缓存", "Redis", "GENERAL_KNOWLEDGE", "CONFIRMED");
        insertFact(resumeId, "待确认的用户补充：Redis", "Redis", "USER_ADDED", "PENDING");
        insertFact(resumeId, "熟悉 Kafka", "Kafka", "USER_CONFIRMED", "CONFIRMED");

        long otherResume = insertResume("另一份简历");
        insertFact(otherResume, "使用 Redis 做其他项目缓存", "Redis", "USER_CONFIRMED", "CONFIRMED");

        EvidenceSet result = service.retrieve("请介绍 Redis 缓存经验", resumeId, jobId, 8192);

        assertThat(result.facts()).extracting(EvidenceFact::id)
                .containsExactly(confirmed, pending);
        assertThat(result.facts()).allSatisfy(fact -> {
            assertThat(fact.content()).doesNotContain("SECRET");
            assertThat(fact.confirmStatus()).isIn("CONFIRMED", "PENDING");
            assertThat(fact.sourceType()).isIn("USER_CONFIRMED", "RESUME_EXTRACTED");
        });
        // 只保留未被拒绝/删除的岗位要求
        assertThat(result.jobRequirements()).extracting(JobRequirementEvidence::skill)
                .containsExactly("Redis");
        assertThat(result.coverage().hasEvidence()).isTrue();
        assertThat(result.coverage().jobRequirementCount()).isEqualTo(1);
        assertThat(result.coverage().returnedCount()).isEqualTo(2);
        assertThat(result.coverage().keywordCount()).isGreaterThan(0);
    }

    @Test
    void emptyQuestionOrNoMatchReturnsEmptyEvidenceWithoutReadFallbackToFullText() {
        long resumeId = insertResume("使用 Redis 做缓存的整份简历原文");
        insertFact(resumeId, "使用 Redis 做订单缓存", "Redis", "USER_CONFIRMED", "CONFIRMED");

        EvidenceSet emptyQuestion = service.retrieve("", resumeId, null, 8192);
        assertThat(emptyQuestion.facts()).isEmpty();
        assertThat(emptyQuestion.coverage().hasEvidence()).isFalse();
        assertThat(emptyQuestion.coverage().keywordCount()).isZero();

        long noFactResume = insertResume("使用 Redis 做缓存的整份简历原文");
        EvidenceSet noFacts = service.retrieve("Redis 缓存", noFactResume, null, 8192);
        assertThat(noFacts.facts()).isEmpty();
        assertThat(noFacts.coverage().hasEvidence()).isFalse();

        EvidenceSet unrelated = service.retrieve("完全无关的词汇组合", resumeId, null, 8192);
        assertThat(unrelated.facts()).isEmpty();
        assertThat(unrelated.coverage().hasEvidence()).isFalse();
    }

    @Test
    void appliesTopKAndBudgetWhileKeepingAtLeastThreeFacts() {
        long resumeId = insertResume("简历");
        for (int i = 1; i <= 6; i++) {
            insertFact(resumeId, "Redis 缓存项目" + i + "，用于订单系统优化",
                    "Redis", "USER_CONFIRMED", "CONFIRMED");
        }

        EvidenceSet topK = service.retrieve("Redis 缓存", resumeId, null, 8192, 4);
        assertThat(topK.facts()).hasSize(4);
        assertThat(topK.coverage().topK()).isEqualTo(4);
        assertThat(topK.coverage().candidateCount()).isEqualTo(6);
        assertThat(topK.coverage().topKCandidateCount()).isEqualTo(4);
        assertThat(topK.coverage().returnedCount()).isEqualTo(4);
        assertThat(topK.coverage().droppedByTopK()).isEqualTo(2);
        assertThat(topK.coverage().droppedByBudget()).isZero();

        EvidenceSet budget = service.retrieve("Redis 缓存", resumeId, null, 10, 8);
        // context_window=10 → 35% 预算约 3 token；仍至少保留 3 条
        assertThat(budget.coverage().budgetTokens()).isEqualTo(3);
        assertThat(budget.coverage().returnedCount()).isEqualTo(3);
        assertThat(budget.facts()).hasSize(3);
        assertThat(budget.coverage().droppedByBudget()).isEqualTo(3);
        assertThat(budget.coverage().hasEvidence()).isTrue();
    }

    @Test
    void deletedOrEditedFactIsImmediatelyExcluded() {
        long resumeId = insertResume("简历");
        long oldFact = insertFact(resumeId, "使用 Redis 做缓存", "Redis", "USER_CONFIRMED", "CONFIRMED");
        assertThat(service.retrieve("Redis 缓存", resumeId, null, 8192).facts())
                .extracting(EvidenceFact::id).containsExactly(oldFact);

        jdbcTemplate.update("UPDATE project_fact SET confirm_status = 'DELETED' WHERE id = ?", oldFact);
        assertThat(service.retrieve("Redis 缓存", resumeId, null, 8192).facts()).isEmpty();

        long newFact = insertFact(resumeId, "使用 Redis 分布式锁优化支付", "Redis",
                "USER_CONFIRMED", "CONFIRMED");
        EvidenceSet afterEdit = service.retrieve("Redis 缓存", resumeId, null, 8192);
        assertThat(afterEdit.facts()).extracting(EvidenceFact::id).containsExactly(newFact);
        assertThat(afterEdit.facts().get(0).content()).doesNotContain("使用 Redis 做缓存");
    }

    @Test
    void fallbackIndexPathIsUsedWhenFts5Unavailable() {
        long resumeId = insertResume("简历");
        long beforeSchema = insertFact(resumeId, "使用 Redis 做历史缓存", "Redis",
                "USER_CONFIRMED", "CONFIRMED");

        // 模拟 FTS5 不可用：建回退表 + 触发器 + 补灌
        FtsSupport fallbackSupport = new FtsSupport(jdbcTemplate);
        fallbackSupport.ensureSchema(false);
        EvidenceRetrievalService fallbackService =
                new EvidenceRetrievalService(jdbcTemplate, fallbackSupport, new TokenEstimator());

        long afterSchema = insertFact(resumeId, "使用 Redis 做实时缓存", "Redis",
                "USER_CONFIRMED", "CONFIRMED");
        EvidenceSet result = fallbackService.retrieve("Redis 缓存", resumeId, null, 8192);

        assertThat(result.facts()).extracting(EvidenceFact::id)
                .contains(beforeSchema, afterSchema);
        assertThat(result.coverage().fts5()).isFalse();
        assertThat(result.coverage().usedFts()).isFalse();

        jdbcTemplate.update("UPDATE project_fact SET confirm_status = 'DELETED' WHERE id = ?", afterSchema);
        assertThat(fallbackService.retrieve("Redis 缓存", resumeId, null, 8192).facts())
                .extracting(EvidenceFact::id).containsExactly(beforeSchema);
    }

    @Test
    void validatesResumeAndJobExistence() {
        assertThatThrownBy(() -> service.retrieve("Redis", 999_999L, null, 8192))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("简历不存在");

        long resumeId = insertResume("简历");
        assertThatThrownBy(() -> service.retrieve("Redis", resumeId, 999_999L, 8192))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("岗位不存在");
    }

    @Test
    void neverQueriesResumeFullText() {
        long resumeId = insertResume("FULL-TEXT-SHOULD-NEVER-BE-QUERIED");
        insertFact(resumeId, "使用 Redis 做缓存", "Redis", "USER_CONFIRMED", "CONFIRMED");

        RecordingJdbcTemplate recording = new RecordingJdbcTemplate(jdbcTemplate.getDataSource());
        FtsSupport recordingSupport = new FtsSupport(recording);
        boolean fts5 = recordingSupport.probe();
        recordingSupport.ensureSchema(fts5);
        EvidenceRetrievalService recordingService =
                new EvidenceRetrievalService(recording, recordingSupport, new TokenEstimator());
        recording.sqls.clear();

        EvidenceSet result = recordingService.retrieve("Redis 缓存", resumeId, null, 8192);

        assertThat(result.facts()).hasSize(1);
        assertThat(recording.sqls).isNotEmpty();
        assertThat(recording.sqls)
                .allSatisfy(sql -> assertThat(sql.toLowerCase()).doesNotContain("content_text"));
    }

    @Test
    void retrievesFromThousandFactsWithinFiftyMilliseconds() {
        long resumeId = insertResume("性能测试简历");
        List<Object[]> batch = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            batch.add(new Object[] {
                resumeId,
                "项目" + i + "：使用 Redis 做缓存，支撑订单系统与支付系统"
            });
        }
        jdbcTemplate.batchUpdate("""
                INSERT INTO project_fact (resume_id, category, content, tech_terms, source_type, confirm_status)
                VALUES (?, 'TECH_USAGE', ?, 'Redis', 'USER_CONFIRMED', 'CONFIRMED')
                """, batch);

        // 预热一次，避免首次 JIT/索引连接影响计时
        service.retrieve("Redis 缓存 订单", resumeId, null, 8192);
        long started = System.nanoTime();
        int runs = 5;
        for (int i = 0; i < runs; i++) {
            EvidenceSet result = service.retrieve("Redis 缓存 订单", resumeId, null, 8192);
            assertThat(result.coverage().hasEvidence()).isTrue();
        }
        double avgMs = (System.nanoTime() - started) / 1_000_000.0 / runs;
        assertThat(avgMs).isLessThan(50.0);
    }

    @Test
    void keywordExtractorKeepsTechTermsAndDropsQuestionWords() {
        Set<String> keywords = QueryKeywordExtractor.extract("请介绍一下 Redis 缓存如何解决高并发问题");
        assertThat(keywords).contains("redis", "缓存", "高并发");
        assertThat(keywords).doesNotContain("请介绍", "如何", "问题", "一下");
        assertThat(QueryKeywordExtractor.extract(null)).isEmpty();
        assertThat(QueryKeywordExtractor.extract("   ")).isEmpty();
    }

    /** 记录 JdbcTemplate 实际执行的 SQL；用于断言未查询 content_text。 */
    private static final class RecordingJdbcTemplate extends JdbcTemplate {

        private final List<String> sqls = new ArrayList<>();

        private RecordingJdbcTemplate(javax.sql.DataSource dataSource) {
            super(dataSource);
        }

        @Override
        public <T> List<T> query(String sql, RowMapper<T> rowMapper, Object... args) {
            sqls.add(sql);
            return super.query(sql, rowMapper, args);
        }

        @Override
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            sqls.add(sql);
            return super.queryForObject(sql, requiredType, args);
        }
    }
}
