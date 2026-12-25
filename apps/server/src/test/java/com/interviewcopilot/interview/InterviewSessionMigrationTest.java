package com.interviewcopilot.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * IT-INTV-001：V7 迁移在真实 Spring 上下文中的落地（TASK-081）。
 *
 * <p>验证：4 个新列存在；既有行可读且 retention/voice 默认值正确；CHECK 约束拒绝
 * 非法角色、IDEAL 扮演对象、非法留存与非法语音值。
 */
@SpringBootTest
class InterviewSessionMigrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM interview_session");
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
    }

    private long insertChatSession() {
        jdbc.update("""
                INSERT INTO chat_session (title, scene)
                VALUES ('迁移测试会话', 'MOCK_INTERVIEW')
                """);
        return jdbc.queryForObject("SELECT id FROM chat_session ORDER BY id DESC LIMIT 1", Long.class);
    }

    private void insertInterview(long chatSessionId) {
        jdbc.update("""
                INSERT INTO interview_session (session_id, mode, status)
                VALUES (?, 'MOCK_INTERVIEW', 'ACTIVE')
                """, chatSessionId);
    }

    @Test
    void v7AddsRoleRetentionAndVoiceColumns() {
        List<String> columns = jdbc.queryForList(
                "SELECT name FROM pragma_table_info('interview_session')", String.class);
        assertThat(columns).contains(
                "user_role", "ai_persona", "transcript_retention", "voice_enabled");
        // 既有 V3 列保持不变
        assertThat(columns).contains(
                "session_id", "resume_id", "job_id", "mode", "answer_mode",
                "difficulty", "planned_turns", "status", "started_at", "ended_at");
    }

    @Test
    void legacyInsertUsesDefaultsAndAllowsNullRoleColumns() {
        long chatSessionId = insertChatSession();
        insertInterview(chatSessionId);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT user_role, ai_persona, transcript_retention, voice_enabled "
                        + "FROM interview_session WHERE session_id = ?", chatSessionId);
        assertThat(row.get("user_role")).isNull();
        assertThat(row.get("ai_persona")).isNull();
        assertThat(row.get("transcript_retention")).isEqualTo("DISCARD");
        assertThat(((Number) row.get("voice_enabled")).intValue()).isZero();
    }

    @Test
    void checkConstraintsRejectInvalidValues() {
        long chatSessionId = insertChatSession();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO interview_session (session_id, mode, status, user_role)
                VALUES (?, 'MOCK_INTERVIEW', 'ACTIVE', 'BOTH')
                """, chatSessionId))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO interview_session (session_id, mode, status, ai_persona)
                VALUES (?, 'MOCK_INTERVIEW', 'ACTIVE', 'IDEAL')
                """, chatSessionId))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO interview_session (session_id, mode, status, transcript_retention)
                VALUES (?, 'MOCK_INTERVIEW', 'ACTIVE', 'KEEP')
                """, chatSessionId))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO interview_session (session_id, mode, status, voice_enabled)
                VALUES (?, 'MOCK_INTERVIEW', 'ACTIVE', 2)
                """, chatSessionId))
                .isInstanceOf(DataAccessException.class);

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_session WHERE session_id = ?",
                Integer.class, chatSessionId);
        assertThat(count).isZero();
    }

    @Test
    void validRoleAndRetentionValuesAreAccepted() {
        long chatSessionId = insertChatSession();
        jdbc.update("""
                INSERT INTO interview_session
                    (session_id, mode, status, user_role, ai_persona, transcript_retention, voice_enabled)
                VALUES (?, 'MOCK_INTERVIEW', 'ACTIVE', 'INTERVIEWER', 'SELF', 'SAVE', 1)
                """, chatSessionId);

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT user_role, ai_persona, transcript_retention, voice_enabled "
                        + "FROM interview_session WHERE session_id = ?", chatSessionId);
        assertThat(row.get("user_role")).isEqualTo("INTERVIEWER");
        assertThat(row.get("ai_persona")).isEqualTo("SELF");
        assertThat(row.get("transcript_retention")).isEqualTo("SAVE");
        assertThat(((Number) row.get("voice_enabled")).intValue()).isEqualTo(1);
    }
}
