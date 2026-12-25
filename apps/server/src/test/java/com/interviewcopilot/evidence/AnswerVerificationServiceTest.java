package com.interviewcopilot.evidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.interviewcopilot.common.error.BusinessException;

/**
 * IT-EVID-003：事实核查器落库（TASK-078）。
 *
 * <p>覆盖：编造 claim 被剥离并写入 `answer_evidence`、通用知识记录、证据数字缺失、
 * 已删除事实不再被引用、重复核查全量替换、消息不存在/非法 JSON 的失败语义。
 */
@SpringBootTest
class AnswerVerificationServiceTest {

    @Autowired
    private AnswerVerificationService service;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        jdbc.update("DELETE FROM answer_evidence");
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM project_fact_source");
        jdbc.update("DELETE FROM project_fact");
        jdbc.update("DELETE FROM project_experience");
        jdbc.update("DELETE FROM work_experience");
        jdbc.update("DELETE FROM resume_document");
    }

    private long insertResume() {
        jdbc.update("""
                INSERT INTO resume_document (title, source_type, content_text)
                VALUES ('核查测试简历', 'TEXT', 'RESUME-FULL-TEXT-SECRET')
                """);
        return jdbc.queryForObject("SELECT id FROM resume_document ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long insertFact(long resumeId, String content, String sourceType, String confirmStatus) {
        jdbc.update("""
                INSERT INTO project_fact
                    (resume_id, category, content, tech_terms, source_type, confirm_status)
                VALUES (?, 'RESPONSIBILITY', ?, 'Redis', ?, ?)
                """, resumeId, content, sourceType, confirmStatus);
        return jdbc.queryForObject(
                "SELECT id FROM project_fact WHERE resume_id = ? AND content = ?",
                Long.class, resumeId, content);
    }

    private long insertAssistantMessage() {
        jdbc.update("INSERT INTO chat_session (title, scene) VALUES ('核查会话', 'QA')");
        long sessionId = jdbc.queryForObject(
                "SELECT id FROM chat_session ORDER BY id DESC LIMIT 1", Long.class);
        jdbc.update("""
                INSERT INTO chat_message (session_id, seq, role, content, status)
                VALUES (?, 1, 'assistant', '', 'COMPLETED')
                """, sessionId);
        return jdbc.queryForObject(
                "SELECT id FROM chat_message WHERE session_id = ? ORDER BY id DESC LIMIT 1",
                Long.class, sessionId);
    }

    private static String rawJson(String markdown, long factId, String claimText) {
        return """
                {
                  "answerMarkdown": "%s",
                  "usedFactIds": [%d],
                  "claims": [
                    {"text": "%s", "factId": %d, "kind": "PROJECT"},
                    {"text": "我主导了支付系统重构", "factId": null, "kind": "PROJECT"},
                    {"text": "缓存击穿可通过互斥重建解决", "factId": null, "kind": "GENERAL"}
                  ],
                  "gaps": ["补充缺口"],
                  "followUps": ["如果缓存雪崩怎么办？"]
                }
                """.formatted(markdown, factId, claimText, factId);
    }

    private List<AnswerEvidenceMapper.Row> rows(long messageId) {
        return jdbc.query("""
                SELECT id, assistant_message_id, fact_id, support_level, reason, claim_excerpt, created_at
                FROM answer_evidence WHERE assistant_message_id = ? ORDER BY id
                """, (rs, rowNum) -> new AnswerEvidenceMapper.Row(
                rs.getLong("id"),
                rs.getLong("assistant_message_id"),
                rs.getObject("fact_id") == null ? null : ((Number) rs.getObject("fact_id")).longValue(),
                rs.getString("support_level"),
                rs.getString("reason"),
                rs.getString("claim_excerpt"),
                rs.getString("created_at")), messageId);
    }

    @Test
    void verifyAndPersistStripsFabricationAndWritesEvidenceRows() {
        long resumeId = insertResume();
        long factId = insertFact(resumeId, "负责 Redis 缓存重构", "USER_CONFIRMED", "CONFIRMED");
        long messageId = insertAssistantMessage();
        String markdown = "我负责 Redis 缓存重构。我主导了支付系统重构。缓存击穿可通过互斥重建解决。";

        AnswerVerification verification = service.verifyAndPersist(
                rawJson(markdown, factId, "我负责 Redis 缓存重构"), resumeId, messageId);

        assertThat(verification.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(verification.answerMarkdown()).contains("我负责 Redis 缓存重构")
                .doesNotContain("我主导了支付系统重构")
                .contains("缓存击穿可通过互斥重建解决");
        assertThat(verification.usedFactIds()).containsExactly(factId);
        assertThat(verification.gaps()).contains("补充缺口").anyMatch(gap -> gap.contains("缺量化指标"));
        assertThat(verification.answerMarkdown()).doesNotContain("RESUME-FULL-TEXT-SECRET");

        List<AnswerEvidenceMapper.Row> rows = rows(messageId);
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).supportLevel()).isEqualTo("SUPPORTED");
        assertThat(rows.get(0).factId()).isEqualTo(factId);
        assertThat(rows.get(0).claimExcerpt()).isEqualTo("我负责 Redis 缓存重构");
        assertThat(rows.get(1).supportLevel()).isEqualTo("UNSUPPORTED");
        assertThat(rows.get(1).factId()).isNull();
        assertThat(rows.get(1).reason()).contains("C1");
        assertThat(rows.get(2).supportLevel()).isEqualTo("GENERAL");
        assertThat(rows.get(2).factId()).isNull();
    }

    @Test
    void reverifyReplacesPreviousRowsForSameMessage() {
        long resumeId = insertResume();
        long factId = insertFact(resumeId, "负责 Redis 缓存重构", "USER_CONFIRMED", "CONFIRMED");
        long messageId = insertAssistantMessage();

        service.verifyAndPersist(
                rawJson("我负责 Redis 缓存重构。", factId, "我负责 Redis 缓存重构"), resumeId, messageId);
        assertThat(rows(messageId)).hasSize(3);

        service.verifyAndPersist(
                rawJson("我负责 Redis 缓存重构。", factId, "我负责 Redis 缓存重构"), resumeId, messageId);

        assertThat(rows(messageId)).hasSize(3);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM answer_evidence WHERE assistant_message_id = ?",
                Integer.class, messageId)).isEqualTo(3);
    }

    @Test
    void deletedFactIsNoLongerReferencedAndPreviousRowIsReplaced() {
        long resumeId = insertResume();
        long factId = insertFact(resumeId, "负责 Redis 缓存重构", "USER_CONFIRMED", "CONFIRMED");
        long messageId = insertAssistantMessage();
        service.verifyAndPersist(
                rawJson("我负责 Redis 缓存重构。", factId, "我负责 Redis 缓存重构"), resumeId, messageId);
        assertThat(rows(messageId).get(0).supportLevel()).isEqualTo("SUPPORTED");
        assertThat(rows(messageId).get(0).factId()).isEqualTo(factId);

        jdbc.update("UPDATE project_fact SET confirm_status = 'DELETED' WHERE id = ?", factId);
        AnswerVerification afterDelete = service.verifyAndPersist(
                rawJson("我负责 Redis 缓存重构。", factId, "我负责 Redis 缓存重构"), resumeId, messageId);

        assertThat(afterDelete.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(afterDelete.answerMarkdown()).doesNotContain("我负责 Redis 缓存重构");
        assertThat(afterDelete.usedFactIds()).isEmpty();
        List<AnswerEvidenceMapper.Row> rows = rows(messageId);
        assertThat(rows.get(0).supportLevel()).isEqualTo("UNSUPPORTED");
        assertThat(rows.get(0).factId()).isNull();
        assertThat(rows.get(0).reason()).contains("C2");
    }

    @Test
    void otherResumeFactPersistsWithoutCrossResumeFactLink() {
        long resumeId = insertResume();
        long otherResumeId = insertResume();
        long otherFact = insertFact(otherResumeId, "负责 Kafka 改造", "USER_CONFIRMED", "CONFIRMED");
        long messageId = insertAssistantMessage();

        AnswerVerification result = service.verifyAndPersist(
                """
                {"answerMarkdown":"我负责 Kafka 改造。","usedFactIds":[],"claims":[
                  {"text":"我负责 Kafka 改造","factId":%d,"kind":"PROJECT"}],
                 "gaps":[],"followUps":[]}
                """.formatted(otherFact),
                resumeId, messageId);

        assertThat(result.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(result.answerMarkdown()).doesNotContain("我负责 Kafka 改造");
        assertThat(rows(messageId)).singleElement().satisfies(row -> {
            assertThat(row.supportLevel()).isEqualTo("UNSUPPORTED");
            assertThat(row.factId()).isNull();
            assertThat(row.reason()).contains("C2");
        });
    }

    @Test
    void missingMessageOrInvalidJsonFailsWithoutWriting() {
        long resumeId = insertResume();
        long factId = insertFact(resumeId, "负责 Redis 缓存重构", "USER_CONFIRMED", "CONFIRMED");
        long messageId = insertAssistantMessage();

        assertThatThrownBy(() -> service.verifyAndPersist(
                rawJson("我负责 Redis 缓存重构。", factId, "我负责 Redis 缓存重构"),
                resumeId, 999_999L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("助手消息不存在");

        assertThatThrownBy(() -> service.verifyAndPersist("不是 JSON", resumeId, messageId))
                .isInstanceOf(AnswerPayloadParser.InvalidAnswerPayloadException.class);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM answer_evidence", Integer.class)).isZero();
    }

    @Test
    void principleModePersistsStrippedProjectClaimsAsUnsupported() {
        long resumeId = insertResume();
        long factId = insertFact(resumeId, "负责 Redis 缓存重构", "USER_CONFIRMED", "CONFIRMED");
        long messageId = insertAssistantMessage();
        String raw = """
                {"answerMarkdown":"我负责 Redis 缓存重构。缓存击穿可通过互斥重建解决。",
                 "usedFactIds":[%d],"claims":[
                   {"text":"我负责 Redis 缓存重构","factId":%d,"kind":"PROJECT"},
                   {"text":"缓存击穿可通过互斥重建解决","factId":null,"kind":"GENERAL"}],
                 "gaps":[],"followUps":[]}
                """.formatted(factId, factId);

        AnswerVerification result = service.verifyAndPersist(
                raw, resumeId, messageId, AnswerMode.PRINCIPLE);

        assertThat(result.status()).isEqualTo(AnswerStatus.UNSUPPORTED);
        assertThat(result.answerMarkdown()).doesNotContain("我负责 Redis 缓存重构")
                .contains("缓存击穿可通过互斥重建解决");
        assertThat(result.usedFactIds()).isEmpty();
        List<AnswerEvidenceMapper.Row> rows = rows(messageId);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).supportLevel()).isEqualTo("UNSUPPORTED");
        assertThat(rows.get(0).factId()).isNull();
        assertThat(rows.get(0).reason()).contains("PRINCIPLE");
        assertThat(rows.get(1).supportLevel()).isEqualTo("GENERAL");
    }

    @Test
    void verifyDoesNotPersistOrModifyFacts() {
        long resumeId = insertResume();
        long factId = insertFact(resumeId, "负责 Redis 缓存重构", "USER_CONFIRMED", "CONFIRMED");
        long messageId = insertAssistantMessage();
        String before = jdbc.queryForObject(
                "SELECT content FROM project_fact WHERE id = ?", String.class, factId);

        AnswerVerification verification = service.verifyRaw(
                rawJson("我负责 Redis 缓存重构。", factId, "我负责 Redis 缓存重构"), resumeId);

        assertThat(verification.claims()).isNotEmpty();
        assertThat(rows(messageId)).isEmpty();
        assertThat(jdbc.queryForObject(
                "SELECT content FROM project_fact WHERE id = ?", String.class, factId)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM answer_evidence", Integer.class)).isZero();
    }
}
