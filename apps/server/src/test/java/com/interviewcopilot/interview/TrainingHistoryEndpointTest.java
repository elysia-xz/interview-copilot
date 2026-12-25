package com.interviewcopilot.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * IT-INTV-006：历史训练记录与两次并列对比（TASK-090）。
 *
 * <p>覆盖：按时间倒序列表（含 evaluatedTurns/hasReport）、删除会话后列表不残留、对比接口返回两份报告
 * 与“不虚构进步曲线”说明且不含趋势/差值字段、已删除记录对比 → 404、参数非法 → 400。
 */
@SpringBootTest
@AutoConfigureMockMvc
class TrainingHistoryEndpointTest {

    private static final String TOKEN = "test-local-token-0123456789abcdef";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String GOOD_ANSWER =
            "我负责 Redis 缓存重构，因为要解决缓存击穿，所以采用互斥重建方案并权衡了性能取舍，命中率提升 30%，最终上线。";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbc;

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM interview_evaluation");
        jdbc.update("DELETE FROM interview_session");
        jdbc.update("DELETE FROM chat_message");
        jdbc.update("DELETE FROM chat_session");
        jdbc.update("DELETE FROM job_requirement");
        jdbc.update("DELETE FROM job_profile");
    }

    private long[] createInterview(String title, String userRole, String startedAt) {
        jdbc.update("INSERT INTO chat_session (title, scene) VALUES (?, 'MOCK_INTERVIEW')", title);
        long chatId = jdbc.queryForObject(
                "SELECT id FROM chat_session ORDER BY id DESC LIMIT 1", Long.class);
        jdbc.update("""
                INSERT INTO interview_session
                    (session_id, mode, status, user_role, ai_persona, transcript_retention,
                     voice_enabled, started_at)
                VALUES (?, 'MOCK_INTERVIEW', 'FINISHED', ?, 'SELF', 'SAVE', 0, ?)
                """, chatId, userRole, startedAt);
        long id = jdbc.queryForObject(
                "SELECT id FROM interview_session ORDER BY id DESC LIMIT 1", Long.class);
        return new long[] {id, chatId};
    }

    private void addMessage(long chatSessionId, String role, String content) {
        int nextSeq = jdbc.queryForObject(
                "SELECT COALESCE(MAX(seq), 0) + 1 FROM chat_message WHERE session_id = ?",
                Integer.class, chatSessionId);
        jdbc.update("""
                INSERT INTO chat_message (session_id, seq, role, content, status)
                VALUES (?, ?, ?, ?, 'COMPLETED')
                """, chatSessionId, nextSeq, role, content);
    }

    private void evaluate(long interviewId) throws Exception {
        mockMvc.perform(post("/interview/sessions/" + interviewId + "/evaluations")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk());
    }

    private JsonNode history() throws Exception {
        MvcResult result = mockMvc.perform(get("/interview/sessions").header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andReturn();
        return MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("items");
    }

    private JsonNode compare(long left, long right) throws Exception {
        MvcResult result = mockMvc.perform(get("/interview/sessions/compare")
                        .param("left", String.valueOf(left))
                        .param("right", String.valueOf(right))
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk())
                .andReturn();
        return MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }

    @Test
    void historyListsSessionsNewestFirstWithEvaluationCounts() throws Exception {
        long[] older = createInterview("较早训练", "CANDIDATE", "2026-12-01T10:00:00.000Z");
        long[] newer = createInterview("较新训练", "INTERVIEWER", "2026-12-02T10:00:00.000Z");
        addMessage(older[1], "user", GOOD_ANSWER);
        evaluate(older[0]);
        // newer 未评价：hasReport=false、evaluatedTurns=0
        addMessage(newer[1], "assistant", GOOD_ANSWER);

        JsonNode items = history();
        assertThat(items).hasSize(2);
        assertThat(items.get(0).path("interviewId").asLong()).isEqualTo(newer[0]);
        assertThat(items.get(0).path("title").asText()).isEqualTo("较新训练");
        assertThat(items.get(0).path("userRole").asText()).isEqualTo("INTERVIEWER");
        assertThat(items.get(0).path("status").asText()).isEqualTo("FINISHED");
        assertThat(items.get(0).path("evaluatedTurns").asInt()).isZero();
        assertThat(items.get(0).path("hasReport").asBoolean()).isFalse();
        assertThat(items.get(1).path("interviewId").asLong()).isEqualTo(older[0]);
        assertThat(items.get(1).path("userRole").asText()).isEqualTo("CANDIDATE");
        assertThat(items.get(1).path("evaluatedTurns").asInt()).isEqualTo(1);
        assertThat(items.get(1).path("hasReport").asBoolean()).isTrue();
        assertThat(items.toString()).doesNotContain("percent").doesNotContain("trend");
    }

    @Test
    void comparisonReturnsBothReportsWithoutProgressCurveFields() throws Exception {
        long[] first = createInterview("第一轮", "CANDIDATE", "2026-12-01T10:00:00.000Z");
        long[] second = createInterview("第二轮", "CANDIDATE", "2026-12-02T10:00:00.000Z");
        addMessage(first[1], "user", "不知道");
        evaluate(first[0]);
        addMessage(second[1], "user", GOOD_ANSWER);
        evaluate(second[0]);

        JsonNode data = compare(first[0], second[0]);
        assertThat(data.path("leftId").asLong()).isEqualTo(first[0]);
        assertThat(data.path("rightId").asLong()).isEqualTo(second[0]);
        assertThat(data.path("notice").asText())
                .contains("不计算分数差值").contains("不绘制进步曲线");
        assertThat(data.path("left").path("interviewId").asLong()).isEqualTo(first[0]);
        assertThat(data.path("right").path("interviewId").asLong()).isEqualTo(second[0]);
        // 第一份是拒评报告、第二份有评分——并列展示而非推算“提升”
        assertThat(data.path("left").path("blindSpots")).isEmpty();
        assertThat(data.path("right").path("evaluations")).hasSize(1);
        String raw = data.toString();
        assertThat(raw).doesNotContain("trend").doesNotContain("delta").doesNotContain("improvement")
                .doesNotContain("percent").doesNotContain("scoreChange").doesNotContain("growth");
    }

    @Test
    void deletingSessionRemovesHistoryEntryAndComparisonReference() throws Exception {
        long[] kept = createInterview("保留训练", "CANDIDATE", "2026-12-01T10:00:00.000Z");
        long[] removed = createInterview("待删训练", "CANDIDATE", "2026-12-02T10:00:00.000Z");
        addMessage(removed[1], "user", GOOD_ANSWER);
        evaluate(removed[0]);
        assertThat(history()).hasSize(2);

        mockMvc.perform(delete("/chat/sessions/" + removed[1])
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isOk());

        JsonNode items = history();
        assertThat(items).hasSize(1);
        assertThat(items.get(0).path("interviewId").asLong()).isEqualTo(kept[0]);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_evaluation WHERE interview_id = ?",
                Integer.class, removed[0])).isZero();

        mockMvc.perform(get("/interview/sessions/compare")
                        .param("left", String.valueOf(kept[0]))
                        .param("right", String.valueOf(removed[0]))
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"));
        mockMvc.perform(get("/interview/sessions/" + removed[0] + "/report")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound());
    }

    @Test
    void comparisonRejectsMissingOrInvalidIds() throws Exception {
        long[] first = createInterview("已有训练", "CANDIDATE", "2026-12-01T10:00:00.000Z");

        mockMvc.perform(get("/interview/sessions/compare")
                        .param("left", String.valueOf(first[0]))
                        .param("right", "999999")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"));

        mockMvc.perform(get("/interview/sessions/compare")
                        .param("left", "0")
                        .param("right", String.valueOf(first[0]))
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"));

        mockMvc.perform(get("/interview/sessions/compare")
                        .header("X-ICP-Token", TOKEN))
                .andExpect(status().isBadRequest());
    }

    @Test
    void emptyHistoryReturnsEmptyListAndRequiresToken() throws Exception {
        assertThat(history()).isEmpty();

        mockMvc.perform(get("/interview/sessions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SECURITY_UNAUTHORIZED"));
        mockMvc.perform(get("/interview/sessions/compare")
                        .param("left", "1").param("right", "2"))
                .andExpect(status().isUnauthorized());
    }
}
