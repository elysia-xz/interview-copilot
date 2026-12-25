package com.interviewcopilot.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * IT-INTV-004：双角色证据化评价（TASK-088）。
 *
 * <p>覆盖：有据给分（每个分数都必须带逐字来自回答的 quote）、无依据拒评（score=null）、
 * 两种 user_role 下被评价消息不同但都带 user_role 快照、无回答拒绝、幂等替换、无 JD 时 JD_COVERAGE 不评分、
 * 响应不含总分/百分比字段。
 */
@SpringBootTest
@AutoConfigureMockMvc
class InterviewEvaluationEndpointTest {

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

    private long createInterview(String userRole, Long jobId) {
        jdbc.update("INSERT INTO chat_session (title, scene) VALUES ('评价测试', 'MOCK_INTERVIEW')");
        long chatId = jdbc.queryForObject(
                "SELECT id FROM chat_session ORDER BY id DESC LIMIT 1", Long.class);
        jdbc.update("""
                INSERT INTO interview_session
                    (session_id, job_id, mode, status, user_role, ai_persona, transcript_retention, voice_enabled)
                VALUES (?, ?, 'MOCK_INTERVIEW', 'ACTIVE', ?, 'SELF', 'SAVE', 0)
                """, chatId, jobId, userRole);
        return jdbc.queryForObject("SELECT id FROM interview_session ORDER BY id DESC LIMIT 1", Long.class);
    }

    private long createJobWithRedis() {
        jdbc.update("INSERT INTO job_profile (title, raw_text) VALUES ('评价岗位', 'JD')");
        long jobId = jdbc.queryForObject("SELECT id FROM job_profile ORDER BY id DESC LIMIT 1", Long.class);
        jdbc.update("""
                INSERT INTO job_requirement (job_id, category, skill, confirm_status, sort_order)
                VALUES (?, 'MUST', 'Redis', 'CONFIRMED', 0)
                """, jobId);
        jdbc.update("""
                INSERT INTO job_requirement (job_id, category, skill, confirm_status, sort_order)
                VALUES (?, 'NICE', 'Kafka', 'CONFIRMED', 1)
                """, jobId);
        return jobId;
    }

    private void addMessage(long interviewId, String role, String content) {
        long chatId = jdbc.queryForObject(
                "SELECT session_id FROM interview_session WHERE id = ?", Long.class, interviewId);
        int nextSeq = jdbc.queryForObject(
                "SELECT COALESCE(MAX(seq), 0) + 1 FROM chat_message WHERE session_id = ?",
                Integer.class, chatId);
        jdbc.update("""
                INSERT INTO chat_message (session_id, seq, role, content, status)
                VALUES (?, ?, ?, ?, 'COMPLETED')
                """, chatId, nextSeq, role, content);
    }

    private ResultActions postEvaluate(long id) throws Exception {
        return mockMvc.perform(post("/interview/sessions/" + id + "/evaluations")
                .header("X-ICP-Token", TOKEN)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"));
    }

    private JsonNode evaluate(long id) throws Exception {
        MvcResult result = postEvaluate(id).andExpect(status().isOk()).andReturn();
        return MAPPER.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }

    @Test
    void candidateAnswerScoresWithVerbatimQuotesAndRoleSnapshot() throws Exception {
        long jobId = createJobWithRedis();
        long id = createInterview("CANDIDATE", jobId);
        addMessage(id, "assistant", "请介绍 Redis 缓存经验");
        addMessage(id, "user", GOOD_ANSWER);

        JsonNode data = evaluate(id);
        assertThat(data.path("interviewId").asLong()).isEqualTo(id);
        assertThat(data.path("userRole").asText()).isEqualTo("CANDIDATE");
        assertThat(data.path("evaluatedMessageRole").asText()).isEqualTo("user");
        assertThat(data.path("evaluatedSpeaker").asText()).isEqualTo("我（候选人）");
        assertThat(data.path("turnNo").asInt()).isEqualTo(1);
        assertThat(data.path("refused").asBoolean()).isFalse();
        JsonNode dimensions = data.path("dimensions");
        assertThat(dimensions).hasSize(5);

        int scored = 0;
        for (JsonNode dimension : dimensions) {
            if (dimension.path("score").isNumber()) {
                scored++;
                assertThat(dimension.path("quote").asText())
                        .as("有分数的维度必须有逐字来自回答的原话：%s", dimension.path("dimension").asText())
                        .isNotBlank();
                assertThat(GOOD_ANSWER).contains(dimension.path("quote").asText());
            } else {
                assertThat(dimension.has("score")).isFalse(); // non_null 序列化：null 分数被省略
                assertThat(dimension.path("rationale").asText()).isNotEmpty();
            }
        }
        assertThat(scored).isGreaterThanOrEqualTo(4);
        // 不输出总分或百分比
        String raw = data.toString();
        assertThat(raw).doesNotContain("totalScore").doesNotContain("overall").doesNotContain("percent");

        // 落库：五维度各一行，带 user_role 快照；任何分数都必须有 quote
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM interview_evaluation WHERE interview_id = ? ORDER BY id", id);
        assertThat(rows).hasSize(5);
        for (Map<String, Object> row : rows) {
            assertThat(row.get("user_role")).isEqualTo("CANDIDATE");
            assertThat(((Number) row.get("turn_no")).intValue()).isEqualTo(1);
            if (row.get("score") != null) {
                assertThat((String) row.get("quote")).isNotBlank();
                assertThat(GOOD_ANSWER).contains((String) row.get("quote"));
            }
        }
        assertThat(rows.stream().map(r -> String.valueOf(r.get("dimension"))))
                .contains("TECH_ACCURACY", "TECH_DEPTH", "PROJECT_EXPRESSION", "LOGIC", "JD_COVERAGE");
    }

    @Test
    void vagueOrEmptyBasisAnswerIsRefusedWithNoScores() throws Exception {
        long id = createInterview("CANDIDATE", null);
        addMessage(id, "assistant", "请介绍你的项目");
        addMessage(id, "user", "不知道");

        JsonNode data = evaluate(id);
        assertThat(data.path("refused").asBoolean()).isTrue();
        assertThat(data.path("notice").asText()).contains("拒评");
        for (JsonNode dimension : data.path("dimensions")) {
            assertThat(dimension.has("score")).isFalse();
            assertThat(dimension.has("quote")).isFalse();
            assertThat(dimension.path("rationale").asText()).isNotBlank();
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT score, quote FROM interview_evaluation WHERE interview_id = ?", id);
        assertThat(rows).hasSize(5);
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.get("score")).isNull();
            assertThat(row.get("quote")).isNull();
        });
    }

    @Test
    void interviewerSessionEvaluatesAssistantAnswerAsCandidateWithRoleSnapshot() throws Exception {
        long id = createInterview("INTERVIEWER", null);
        addMessage(id, "user", "请介绍一下 Redis 缓存实践");
        addMessage(id, "assistant", GOOD_ANSWER);

        JsonNode data = evaluate(id);
        assertThat(data.path("userRole").asText()).isEqualTo("INTERVIEWER");
        assertThat(data.path("evaluatedMessageRole").asText()).isEqualTo("assistant");
        assertThat(data.path("evaluatedSpeaker").asText()).isEqualTo("AI（模拟我）");
        assertThat(data.path("turnNo").asInt()).isEqualTo(1);
        assertThat(data.path("refused").asBoolean()).isFalse();

        for (JsonNode dimension : data.path("dimensions")) {
            if (dimension.path("score").isNumber()) {
                assertThat(GOOD_ANSWER).contains(dimension.path("quote").asText());
            }
        }
        // 未绑定岗位：JD_COVERAGE 不评分（拒评原因明确）
        JsonNode jd = null;
        for (JsonNode dimension : data.path("dimensions")) {
            if ("JD_COVERAGE".equals(dimension.path("dimension").asText())) {
                jd = dimension;
            }
        }
        assertThat(jd).isNotNull();
        assertThat(jd.path("score").isMissingNode()).isTrue();
        assertThat(jd.path("rationale").asText()).contains("未绑定岗位要求");

        assertThat(jdbc.queryForList(
                "SELECT DISTINCT user_role FROM interview_evaluation WHERE interview_id = ?",
                String.class, id)).containsExactly("INTERVIEWER");
    }

    @Test
    void evaluationIsIdempotentForSameTurnAndRequiresAnAnswer() throws Exception {
        long id = createInterview("CANDIDATE", null);
        postEvaluate(id)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.message").value(
                        org.hamcrest.Matchers.containsString("还没有可评价的候选人回答")));

        addMessage(id, "user", GOOD_ANSWER);
        evaluate(id);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_evaluation WHERE interview_id = ?", Integer.class, id))
                .isEqualTo(5);

        JsonNode again = evaluate(id);
        assertThat(again.path("turnNo").asInt()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_evaluation WHERE interview_id = ?", Integer.class, id))
                .isEqualTo(5);

        // 又一条回答 → turnNo=2，两份评价并存
        addMessage(id, "user", GOOD_ANSWER);
        JsonNode second = evaluate(id);
        assertThat(second.path("turnNo").asInt()).isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM interview_evaluation WHERE interview_id = ?", Integer.class, id))
                .isEqualTo(10);
    }

    @Test
    void nonExistentInterviewReturns404() throws Exception {
        postEvaluate(999999)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("COMMON_NOT_FOUND"));
    }
}
